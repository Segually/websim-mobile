package dev.segually.websim.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.dataTaskWithURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIPopoverArrowDirectionAny
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Pickers and the share sheet. The delegates are kept in fields: UIKit only holds them weakly. */
@OptIn(ExperimentalForeignApi::class)
internal object IosFiles {
    private var mediaDelegate: MediaDelegate? = null
    private var documentDelegate: DocumentDelegate? = null

    /** Photos and videos (the photo library picker needs no permission prompt). */
    fun pickMedia(onPicked: (PickedFile?) -> Unit) {
        val top = topViewController() ?: return onPicked(null)
        val config = PHPickerConfiguration().apply {
            selectionLimit = 1
            filter = PHPickerFilter.anyFilterMatchingSubfilters(listOf(PHPickerFilter.imagesFilter, PHPickerFilter.videosFilter))
        }
        val picker = PHPickerViewController(config)
        val delegate = MediaDelegate(onPicked).also { mediaDelegate = it }
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
    }

    /** Any file, from the Files app. */
    fun pickFile(onPicked: (PickedFile?) -> Unit) {
        val top = topViewController() ?: return onPicked(null)
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        val delegate = DocumentDelegate(onPicked).also { documentDelegate = it }
        picker.delegate = delegate
        top.presentViewController(picker, animated = true, completion = null)
    }

    /** Hands a file to the share sheet ("Save to Files", AirDrop, ...). */
    fun share(bytes: ByteArray, fileName: String): Boolean {
        val top = topViewController() ?: return false
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + fileName.replace('/', '_'))
        if (!bytes.toNSData().writeToURL(url, atomically = true)) return false
        val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
        sheet.popoverPresentationController?.apply {
            sourceView = top.view
            sourceRect = platform.CoreGraphics.CGRectMake(top.view.bounds.useContents { size.width / 2 }, top.view.bounds.useContents { size.height / 2 }, 0.0, 0.0)
            permittedArrowDirections = UIPopoverArrowDirectionAny
        }
        top.presentViewController(sheet, animated = true, completion = null)
        return true
    }

    /** Downloads [url] and offers the result in the share sheet. */
    fun download(url: String, fileName: String) {
        val nsUrl = NSURL.URLWithString(url) ?: return
        NSURLSession.sharedSession.dataTaskWithURL(nsUrl) { data, response, _ ->
            val ok = (response as? NSHTTPURLResponse)?.statusCode in 200L..299L
            if (data != null && ok) dispatch_async(dispatch_get_main_queue()) { share(data.toByteArray(), fileName) }
        }.resume()
    }

    private class MediaDelegate(private val onPicked: (PickedFile?) -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
        override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
            picker.dismissViewControllerAnimated(true, completion = null)
            val result = didFinishPicking.firstOrNull() as? PHPickerResult ?: return onPicked(null)
            val provider = result.itemProvider
            val typeId = provider.registeredTypeIdentifiers.firstOrNull() as? String ?: return onPicked(null)
            provider.loadDataRepresentationForTypeIdentifier(typeId) { data: NSData?, _ ->
                if (data == null) return@loadDataRepresentationForTypeIdentifier onPicked(null)
                val type = UTType.typeWithIdentifier(typeId)
                val ext = type?.preferredFilenameExtension
                val base = provider.suggestedName ?: "attachment"
                onPicked(PickedFile(if (ext != null && !base.endsWith(".$ext")) "$base.$ext" else base, type?.preferredMIMEType ?: "application/octet-stream", data.toByteArray()))
            }
        }
    }

    private class DocumentDelegate(private val onPicked: (PickedFile?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return onPicked(null)
            val data = NSData.dataWithContentsOfURL(url) ?: return onPicked(null)
            val name = url.lastPathComponent ?: "attachment"
            val mime = UTType.typeWithFilenameExtension(url.pathExtension ?: "")?.preferredMIMEType ?: "application/octet-stream"
            onPicked(PickedFile(name, mime, data.toByteArray()))
        }

        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onPicked(null)
    }
}
