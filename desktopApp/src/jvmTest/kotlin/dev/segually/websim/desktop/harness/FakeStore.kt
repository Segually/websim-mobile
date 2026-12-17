package dev.segually.websim.desktop.harness

import dev.segually.websim.data.WebsimApi

/** websim's revisions in memory: files per version, drafts that become versions, and a log of the calls a save makes. */
class FakeStore(initial: Map<String, ByteArray>) : RevisionStore {
    class Rev(val files: MutableMap<String, ByteArray>, var draft: Boolean, val parent: Int?, val id: String, var prompt: String? = null)

    val revs = mutableMapOf(1 to Rev(initial.toMutableMap(), false, null, "rev-1"))
    val log = mutableListOf<String>()
    var live = 1
    var auto = true
    /** Set to make the next landing fail as `project_moved` + overlap would. */
    var failLand: String? = null

    /** Every blob fetch, by key (a key is the content's hash, as on websim: equal content, equal key). */
    val blobFetches = mutableListOf<String>()
    private val blobs = mutableMapOf<String, ByteArray>()
    private fun keyOf(b: ByteArray) = "k-" + Workspace.sha256(b).take(16)

    override suspend fun history(projectId: String) = revs.entries.sortedBy { it.key }.map { (v, r) -> RevisionMeta(v, r.parent, r.draft, r.prompt) }
    override suspend fun fileKeys(projectId: String, version: Int) = revs.getValue(version).files.map { (p, b) -> blobs[keyOf(b)] = b; p to keyOf(b) }
    override suspend fun blob(key: String): ByteArray { blobFetches += key; return blobs.getValue(key) }

    override suspend fun draftFor(projectId: String, baseVersion: Int): WebsimApi.SaveTarget {
        revs[baseVersion]?.takeIf { it.draft }?.let { return WebsimApi.SaveTarget(baseVersion, it.id) }
        val v = revs.keys.max() + 1
        revs[v] = Rev(revs.getValue(baseVersion).files.toMutableMap(), true, baseVersion, "rev-$v")
        log += "draft v$v from v$baseVersion"
        return WebsimApi.SaveTarget(v, "rev-$v")
    }

    override suspend fun recordManualEdit(projectId: String, target: WebsimApi.SaveTarget, indexHtml: String, text: String) { revs.getValue(target.version).prompt = text; log += "record v${target.version} '$text'" }

    override suspend fun saveFiles(projectId: String, version: Int, files: List<Triple<String, String, ByteArray>>, replacing: Set<String>) {
        files.forEach { (p, _, b) -> revs.getValue(version).files[p] = b }
        log += "upload v$version ${files.map { it.first }.sorted()} replacing ${replacing.sorted()}"
    }

    override suspend fun deleteAsset(projectId: String, version: Int, path: String) { revs.getValue(version).files.remove(path); log += "delete v$version $path" }

    override suspend fun landDraft(projectId: String, version: Int): Pair<Int, Boolean> {
        failLand?.let { throw dev.segually.websim.data.ApiException(409, it) }
        revs.getValue(version).draft = false; log += "land v$version"; return version to false
    }

    override suspend fun autoSetsCurrent(projectId: String) = auto
    override suspend fun setCurrentVersion(projectId: String, version: Int) { live = version; log += "live v$version" }
    override suspend fun requestScreenshot(projectId: String, version: Int) { log += "screenshot v$version" }
}
