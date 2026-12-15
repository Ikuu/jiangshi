"""Run Jiangshi's SQLDelight statements in SQLite without an Android device."""
import re
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "data/src/commonMain/sqldelight/tachiyomi/data"


def sql(table, name):
    source = (ROOT / f"{table}.sq").read_text()
    return source.split(f"\n{name}:\n", 1)[1].split(";", 1)[0]


class LegacyDataTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.execute("PRAGMA foreign_keys = ON")
        for table in ("mangas", "chapters", "history", "excluded_scanlators",
                      "custom_manga_info", "categories", "mangas_categories"):
            source = (ROOT / f"{table}.sq").read_text()
            schema = re.split(r"^\w+:$", source[source.index("CREATE TABLE"):], maxsplit=1, flags=re.M)[0]
            self.db.executescript(schema.replace(" AS Boolean", ""))
        for source in (1, 2):
            self.db.execute("""INSERT INTO mangas
                (_id, source, url, title, status, favorite, initialized, viewer, hide_title, chapter_flags, date_added)
                VALUES (?, ?, '/series', 'Series', 0, 0, 1, 0, 0, 0, 0)""", (source, source))
            self.chapter(source, "/1", "visible")
        self.db.commit()

    def chapter(self, series, url, group):
        self.db.execute(sql("chapters", "insert"), dict(
            mangaId=series, url=url, name="chapter", scanlator=group, read=0, bookmark=0,
            lastPageRead=0, pagesLeft=20, chapterNumber=1, sourceOrder=0,
            dateFetch=40, dateUpload=40, memo="{}"))

    def snapshot(self, chapter, last, duration):
        self.db.execute(sql("history", "mergeSnapshot"),
                        dict(chapterId=chapter, lastRead=last, duration=duration))

    def test_snapshot_does_not_accumulate_but_reader_does(self):
        self.snapshot(1, 100, 60000)
        self.snapshot(1, 100, 60000)
        self.snapshot(1, 80, 40000)
        self.db.execute(sql("history", "upsert"),
                        dict(historyChapterId=1, historyLastRead=110, historyTimeRead=2000))
        self.assertEqual(self.db.execute("SELECT * FROM history").fetchall(), [(1, 1, 110, 62000)])

    def test_late_reader_write_cannot_rewind_last_read(self):
        for end, elapsed in ((3000, 1000), (2000, 500)):
            self.db.execute(sql("history", "upsert"), dict(
                historyChapterId=1, historyLastRead=end, historyTimeRead=elapsed))
        self.assertEqual(self.db.execute("SELECT * FROM history").fetchall(), [(1, 1, 3000, 1500)])

    def test_matching_urls_are_scoped_to_the_series(self):
        self.snapshot(1, 100, 60000)
        self.snapshot(2, 150, 2000)
        self.assertEqual(self.db.execute(sql("history", "backupByManga"), dict(mangaId=2)).fetchall(),
                         [("/1", 150, 2000)])
        self.db.execute(sql("history", "clearSeries"), dict(mangaId=1))
        self.assertEqual(self.db.execute("SELECT * FROM history").fetchall(), [(2, 2, 150, 2000)])
        self.db.execute(sql("history", "clearChapter"), dict(chapterId=2))
        self.assertEqual(self.db.execute("SELECT * FROM history").fetchall(), [])

    def test_filtered_history_selects_latest_visible_chapter(self):
        self.chapter(1, "/2", "hidden")
        self.db.execute("INSERT INTO excluded_scanlators VALUES (1, 'hidden')")
        self.snapshot(1, 100, 50)
        self.snapshot(3, 200, 60)
        self.db.execute("UPDATE mangas SET favorite=1 WHERE _id=1")
        self.db.execute("UPDATE chapters SET date_upload=80 WHERE _id=3")
        for mode, expected in ((1, 1), (0, 3)):
            args = dict(search="", limit=50, offset=0, apply_filter=mode, include_read=0)
            for name in ("getRecentsBySeries", "getRecentsAll"):
                cur = self.db.execute(sql("history", name), args)
                index = [d[0] for d in cur.description].index("manga_id") - 1
                ids = [row[index] for row in cur if row[index] is not None]
                self.assertEqual(ids, [expected] * (2 if name == "getRecentsAll" else 1))
        rows = self.db.execute(sql("chapters", "getChaptersByMangaId"),
                               dict(manga_id=1, apply_filter=0)).fetchall()
        self.assertEqual({r[2] for r in rows}, {"/1", "/2"})

    def test_legacy_import_keeps_existing_edits(self):
        args = dict(manga_id=1, title="current", author=None, artist=None,
                    description=None, genre=None, status=None)
        self.db.execute(sql("custom_manga_info", "insert"), args)
        for i in (1, 2):
            self.db.execute(sql("custom_manga_info", "importLegacy"), dict(args, manga_id=i, title="old"))
        self.assertEqual(self.db.execute("SELECT title FROM custom_manga_info ORDER BY manga_id").fetchall(),
                         [("current",), ("old",)])

    def test_bulk_category_edits_preserve_mixed_membership_and_roll_back_on_failure(self):
        for i in (1, 2, 3):
            self.db.execute("INSERT INTO categories VALUES (?, 'group', 0, 0, '')", (i,))
        self.db.execute("INSERT INTO mangas_categories VALUES (1,1,1), (2,2,3)")
        self.db.commit()

        def change(name, category):
            query = sql("mangas_categories", name).replace(":mangaIds", "(:a, :b)")
            self.db.execute(query, dict(a=1, b=2, categoryId=category))

        with self.assertRaises(sqlite3.IntegrityError), self.db:
            self.db.execute(sql("mangas", "addFavorite"), dict(addedAt=12, mangaId=1))
            change("addMembership", 999)
        self.assertEqual(self.db.execute("SELECT sum(favorite) FROM mangas").fetchone(), (0,))
        change("removeMembership", 3)
        change("addMembership", 2)
        change("addMembership", 2)
        rows = self.db.execute("SELECT manga_id, category_id FROM mangas_categories ORDER BY 1,2")
        self.assertEqual(rows.fetchall(), [(1, 1), (1, 2), (2, 2)])


if __name__ == "__main__":
    unittest.main()
