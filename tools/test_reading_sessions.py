"""Run the shipped migration and restore statements against SQLite."""
from pathlib import Path
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[1] / "data/src/commonMain/sqldelight/tachiyomi"
SQL = (ROOT / "data/reading_sessions.sq").read_text()


def statement(name):
    return SQL.split(f"\n{name}:\n", 1)[1].split(";", 1)[0]


EARLY = dict(mangaSource=1, mangaUrl="series", mangaTitle="Title", seriesType=0,
             chapterUrl="chapter", chapterNumber=1, startedAt=1000, endedAt=2000,
             duration=1000, pagesRead=1, completed=0)
LATE = dict(EARLY, endedAt=9000, duration=5000, pagesRead=5, completed=1)


class RestoreTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.executescript((ROOT / "migrations/31.sqm").read_text())

    def restore(self, *rows):
        with self.db:
            for row in rows:
                self.db.execute(statement("insert"), row)
                self.db.execute(statement("extendFromBackup"), row)

    def test_overlapping_snapshots(self):
        self.restore(EARLY, LATE, LATE, EARLY)
        self.assertEqual(self.db.execute(
            "SELECT _id, ended_at, duration, pages_read, completed FROM reading_sessions"
        ).fetchall(), [(1, 9000, 5000, 5, 1)])

    def test_older_backup_cannot_undo_completion(self):
        self.restore(LATE, EARLY, dict(LATE, endedAt=10000, completed=0))
        self.assertEqual(self.db.execute(
            "SELECT ended_at, completed FROM reading_sessions"
        ).fetchall(), [(10000, 1)])

    def test_identity_includes_source_series_chapter_and_start(self):
        self.restore(EARLY, dict(LATE, mangaSource=2), dict(LATE, mangaUrl="other"),
                     dict(LATE, chapterUrl="other"), dict(LATE, startedAt=3000))
        self.assertEqual(self.db.execute(
            "SELECT count(*), sum(duration) FROM reading_sessions"
        ).fetchone(), (5, 21000))


if __name__ == "__main__":
    unittest.main()
