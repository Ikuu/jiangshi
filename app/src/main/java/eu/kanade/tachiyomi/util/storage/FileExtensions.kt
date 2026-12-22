package eu.kanade.tachiyomi.util.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.BuildConfig
import java.io.File

/**
 * Returns the uri of a file
 *
 * @param context context of application
 */
fun File.getUriCompat(context: Context): Uri {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".provider", this)
    } else {
        Uri.fromFile(this)
    }
}

/**
 * A URI for this file that other apps can be given access to. Files in a folder the user picked already have one, and
 * can't be opened by their path.
 */
fun UniFile.getShareableUri(context: Context): Uri =
    if (uri.scheme == ContentResolver.SCHEME_FILE) uri.toFile().getUriCompat(context) else uri
