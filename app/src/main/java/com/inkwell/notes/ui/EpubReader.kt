package com.inkwell.notes.ui

import android.content.Context
import android.net.Uri
import com.inkwell.notes.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commit
import kotlinx.coroutines.delay
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** Opens an ePub with Readium: real pagination, real spine, not a text dump. */
@OptIn(ExperimentalReadiumApi::class)
object Epub {

    suspend fun open(context: Context, uri: Uri): Result<Publication> = runCatching {
        val cache = File(context.cacheDir, "reader").apply { mkdirs() }
        // Keep the last few opened books only; the cache is a copy, not the user's library.
        runCatching {
            cache.listFiles { f -> f.name.endsWith(".epub") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(2)
                ?.forEach { it.delete() }
        }
        val file = File(cache, "book-${System.currentTimeMillis()}.epub")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("مش قادر أفتح الملف")

        val httpClient = DefaultHttpClient()
        val retriever = AssetRetriever(context.contentResolver, httpClient)
        val asset = retriever.retrieve(file).getOrElse { error("مش قادر أقرا الكتاب: ${it.message}") }
        val opener = PublicationOpener(
            DefaultPublicationParser(context, httpClient, retriever, pdfFactory = null)
        )
        opener.open(asset, allowUserInteraction = false)
            .getOrElse { error("الملف مش ePub صالح: ${it.message}") }
    }
}

@OptIn(ExperimentalReadiumApi::class)
@Composable
fun EpubView(publication: Publication, fontSp: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Remember where the reader is, so changing the font size reopens at the same place.
    var savedLocator by remember(publication) { mutableStateOf<Locator?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx -> FragmentContainerView(ctx).apply { id = R.id.epub_reader_container } },
    )
    LaunchedEffect(publication, fontSp) {
        val activity = context as? FragmentActivity ?: return@LaunchedEffect
        delay(60)
        val manager = activity.supportFragmentManager
        manager.fragmentFactory = EpubNavigatorFactory(publication).createFragmentFactory(
            initialLocator = savedLocator,
            initialPreferences = EpubPreferences(
                fontSize = fontSp.toDouble(),
                publisherStyles = false,
            ),
            paginationListener = object : EpubNavigatorFragment.PaginationListener {
                override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
                    savedLocator = locator
                }
            },
        )
        manager.commit {
            replace(R.id.epub_reader_container, EpubNavigatorFragment::class.java, null)
        }
    }
}
