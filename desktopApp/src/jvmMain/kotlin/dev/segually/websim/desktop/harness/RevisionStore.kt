package dev.segually.websim.desktop.harness

import dev.segually.websim.data.WebsimApi

/** A saved revision as the project's history lists it; [parent] is the revision it was made from. */
class RevisionMeta(val version: Int, val parent: Int?, val draft: Boolean, val prompt: String?)

/** What the local session needs from websim: the history, a revision's files, and the calls of the site's manual save. */
interface RevisionStore {
    suspend fun history(projectId: String): List<RevisionMeta>
    /** A revision's files as (path, `bucket_key`); the key names the content, so equal keys are equal bytes. */
    suspend fun fileKeys(projectId: String, version: Int): List<Pair<String, String>>
    suspend fun blob(key: String): ByteArray
    suspend fun draftFor(projectId: String, baseVersion: Int): WebsimApi.SaveTarget
    suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String)
    suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>)
    suspend fun deleteAsset(projectId: String, version: Int, path: String)
    /** Saves the draft as a version; the version that landed and whether it was caught up with newer changes. */
    suspend fun landDraft(projectId: String, version: Int): Pair<Int, Boolean>
    suspend fun autoSetsCurrent(projectId: String): Boolean
    suspend fun setCurrentVersion(projectId: String, version: Int)
    suspend fun requestScreenshot(projectId: String, version: Int)
}

/** The real thing: websim's API. */
class WebsimRevisionStore(private val api: WebsimApi) : RevisionStore {
    override suspend fun history(projectId: String) = api.revisions(projectId).map { RevisionMeta(it.version, it.from ?: (it.version - 1).takeIf { v -> v >= 1 }, it.draft, it.prompt) }
    override suspend fun fileKeys(projectId: String, version: Int) = api.revisionFileKeys(projectId, version)
    override suspend fun blob(key: String) = api.projectAsset(key)
    override suspend fun draftFor(projectId: String, baseVersion: Int) = api.draftFor(projectId, baseVersion)
    override suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String) = api.recordManualEdit(projectId, target, indexHtml, text)
    override suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>) = api.saveFiles(projectId, version, files, replacing)
    override suspend fun deleteAsset(projectId: String, version: Int, path: String) = api.deleteAsset(projectId, version, path)
    override suspend fun landDraft(projectId: String, version: Int) = api.landDraft(projectId, version)
    override suspend fun autoSetsCurrent(projectId: String) = api.autoSetsCurrent(projectId)
    override suspend fun setCurrentVersion(projectId: String, version: Int) = api.setCurrentVersion(projectId, version)
    override suspend fun requestScreenshot(projectId: String, version: Int) = api.requestScreenshot(projectId, version)
}
