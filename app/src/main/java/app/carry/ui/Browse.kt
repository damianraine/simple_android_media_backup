package app.carry.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.carry.AppContainer
import app.carry.core.model.Destination
import app.carry.core.sync.BackupPaths
import app.carry.core.sync.FolderPick
import app.carry.core.sync.FolderSearch
import app.carry.data.explain
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BrowseScreen(container: AppContainer, navigator: Navigator, draftPad: DraftPad) {
    val draft = draftPad.draft
    val scope = rememberCoroutineScope()
    var listedShares by remember { mutableStateOf<List<String>?>(null) }
    var extraShares by remember { mutableStateOf<List<String>>(emptyList()) }
    var shareDraft by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(setOf<String>()) }
    var kids by remember { mutableStateOf(mapOf<String, List<String>>()) }
    var loading by remember { mutableStateOf(setOf<String>()) }
    var selectedShare by remember { mutableStateOf(draft?.share) }
    var selectedFolder by remember { mutableStateOf(draft?.folder.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var showAdvanced by remember { mutableStateOf(false) }
    var showShareDetails by remember { mutableStateOf(false) }
    var shareDetail by remember { mutableStateOf<String?>(null) }
    var manualPath by remember { mutableStateOf("") }
    if (draft == null) {
        LaunchedEffect(Unit) { navigator.back() }
        return
    }
    val current = draft
    val shares = listedShares?.let { FolderPick.mergeShares(it, extraShares, current.share) }

    suspend fun loadKids(share: String, folder: String): List<String>? {
        val id = FolderPick.nodeId(share, folder)
        if (id in kids) return kids.getValue(id)
        loading = loading + id
        val found = withContext(Dispatchers.IO) {
            runCatching {
                container.smb.folders(
                    current.host,
                    current.username,
                    current.password,
                    current.domain,
                    share,
                    folder,
                )
            }
        }
        loading = loading - id
        return found.getOrElse {
            problem = explain(it, listOfNotNull(current.password))
            null
        }?.also { listed ->
            kids = kids + (id to listed)
        }
    }

    fun toggleExpand(share: String, folder: String) {
        val id = FolderPick.nodeId(share, folder)
        if (id in open) {
            open = open - id
            return
        }
        if (id in loading) return
        scope.launch {
            if (loadKids(share, folder) != null) open = open + id
        }
    }

    LaunchedEffect(current.host, current.username, current.password, current.domain, attempt) {
        problem = null
        shareDetail = null
        listedShares = null
        kids = emptyMap()
        open = emptySet()
        loading = emptySet()
        val found = withContext(Dispatchers.IO) {
            runCatching {
                container.smb.shareListing(
                    current.host,
                    current.username,
                    current.password,
                    current.domain,
                )
            }
        }
        found.onFailure {
            problem = explain(it, listOfNotNull(current.password))
            listedShares = emptyList()
            return@LaunchedEffect
        }
        val listing = found.getOrThrow()
        listedShares = listing.shares
        shareDetail = listing.detail
        val disks = FolderPick.mergeShares(listedShares.orEmpty(), extraShares, current.share)
        val share = selectedShare?.takeIf { it in disks }
            ?: current.share?.takeIf { it in disks }
            ?: disks.firstOrNull()
        if (share != null) {
            if (selectedShare == null || selectedShare !in disks) selectedShare = share
            val path = if (selectedShare == current.share || selectedShare == share) {
                BackupPaths.folder(selectedFolder.ifBlank { current.folder })
            } else {
                ""
            }
            if (selectedShare == share && current.folder.isNotBlank() && path == BackupPaths.folder(current.folder)) {
                selectedFolder = BackupPaths.folder(current.folder)
            }
            for (folder in FolderPick.ancestorChain(path)) {
                if (loadKids(share, folder) != null) open = open + FolderPick.nodeId(share, folder)
            }
        }
    }

    fun pick(share: String, folder: String) {
        selectedShare = share
        selectedFolder = BackupPaths.folder(folder)
        problem = null
    }

    fun addShare() {
        val name = FolderPick.manualShare(shareDraft) ?: run {
            problem = "That is not a valid share name."
            return
        }
        problem = null
        extraShares = (extraShares + name).distinct()
        shareDraft = ""
        if (selectedShare == null) selectedShare = name
        scope.launch {
            val id = FolderPick.nodeId(name, "")
            if (loadKids(name, "") != null) open = open + id
        }
    }

    fun applyManualPath() {
        val share = selectedShare ?: run {
            problem = "Pick or type a share first."
            return
        }
        val folder = FolderSearch.path(manualPath) ?: run {
            problem = "That path does not look like a folder path."
            return
        }
        problem = null
        busy = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    container.smb.folderExists(
                        current.host,
                        current.username,
                        current.password,
                        current.domain,
                        share,
                        folder,
                    )
                }
            }
            busy = false
            ok.onSuccess { exists ->
                if (!exists) {
                    problem = "That folder was not found on the share. Check the path or create it from the tree."
                } else {
                    pick(share, folder)
                    showAdvanced = false
                }
            }.onFailure {
                problem = explain(it, listOfNotNull(current.password))
            }
        }
    }

    fun save() {
        val share = selectedShare ?: return
        if (busy) return
        busy = true
        scope.launch {
            val id = current.existingId ?: UUID.randomUUID().toString()
            val destination = Destination(
                id = id,
                host = current.host,
                label = current.label.ifBlank { current.host },
                share = share,
                folder = BackupPaths.folder(selectedFolder),
                username = current.username?.ifBlank { null },
                domain = current.domain?.ifBlank { null },
            )
            container.settings.update { saved ->
                saved.copy(
                    destinations = saved.destinations.filterNot { it.id == id } + destination,
                    activeDestinationId = id,
                )
            }
            val password = current.password
            if (password.isNullOrEmpty()) container.vault.forgetPassword(id) else container.vault.setPassword(id, password)
            busy = false
            val firstTime = current.existingId == null
            if (firstTime) navigator.replace(Route.LayoutPick) else navigator.replace(Route.Home)
        }
    }

    fun createFolder() {
        val share = selectedShare ?: return
        if (busy) return
        val parent = selectedFolder
        val parentId = FolderPick.nodeId(share, parent)
        val name = FolderPick.freshChildName(kids[parentId].orEmpty())
        busy = true
        scope.launch {
            val made = withContext(Dispatchers.IO) {
                runCatching {
                    container.smb.makeFolder(
                        current.host,
                        current.username,
                        current.password,
                        current.domain,
                        share,
                        parent,
                        name,
                    )
                }
            }
            busy = false
            made.onSuccess { relative ->
                kids = kids - parentId
                if (loadKids(share, parent) != null) open = open + parentId
                pick(share, relative)
            }.onFailure { problem = explain(it, listOfNotNull(current.password)) }
        }
    }

    val rows = FolderPick.treeRows(shares.orEmpty(), open, kids)
    Column(
        Modifier
            .fillMaxSize()
            .background(Ink)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        OnboardingSteps(current = 3)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Wordmark(40.sp)
            Text("Choose a folder", color = Mist, fontSize = 28.sp, fontWeight = FontWeight.Black)
            Text(current.label, color = Dim, fontSize = 16.sp)
            Text("Tap a row to select it. Use ▸ to open subfolders.", color = Dim, fontSize = 14.sp)
            selectedShare?.let { share ->
                Breadcrumbs(
                    crumbs = FolderPick.breadcrumbs(share, selectedFolder),
                    onCrumb = { crumb -> pick(crumb.share, crumb.folder) },
                )
            }
            if (shares == null && problem == null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Sky, trackColor = Panel)
                    Text("Loading shares from ${current.host}…", color = Dim, fontSize = 14.sp)
                }
            }
            rows.forEach { row ->
                val id = FolderPick.nodeId(row.share, row.folder)
                val chosen = row.share == selectedShare && BackupPaths.folder(row.folder) == BackupPaths.folder(selectedFolder)
                FolderTreeRow(
                    name = row.name,
                    depth = row.depth,
                    open = id in open,
                    waiting = id in loading,
                    chosen = chosen,
                    onExpand = { toggleExpand(row.share, row.folder) },
                    onSelect = { pick(row.share, row.folder) },
                )
            }
            if (shares != null && shares.isEmpty()) {
                Text(
                    "No shares were listed. Some drives hide the list — type a share name below (for example media or PRIVATEPI).",
                    color = Dim,
                    fontSize = 16.sp,
                )
            }
            if (!shareDetail.isNullOrBlank()) {
                Pill(if (showShareDetails) "Hide details" else "Details") { showShareDetails = !showShareDetails }
                if (showShareDetails) {
                    Text(
                        shareDetail!!,
                        color = Dim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
            }
            if (shares != null) {
                Text("Share name", color = Mist, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                SearchBox("e.g. media", shareDraft) { shareDraft = it }
                Pill("Use this share") { addShare() }
            }
            if (problem != null) {
                Text(problem!!, color = Coral, fontSize = 16.sp)
                Pill("Try again") { attempt += 1; problem = null }
            }
            Pill(if (showAdvanced) "Hide typed path" else "Type a folder path (advanced)") {
                showAdvanced = !showAdvanced
            }
            if (showAdvanced) {
                Text(
                    "Paste or type the folder inside the share, using forward slashes.",
                    color = Dim,
                    fontSize = 14.sp,
                )
                SearchBox(
                    placeholder = selectedShare?.let { "$it/backup/phone" } ?: "share/backup",
                    value = manualPath,
                    onChange = { manualPath = it },
                )
                Pill(if (busy) "Checking…" else "Use typed path") { applyManualPath() }
            }
        }
        if (selectedShare != null) {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionButton(
                    if (busy) "Working…" else "New subfolder here",
                    modifier = Modifier.fillMaxWidth(),
                ) { createFolder() }
                ActionButton(
                    if (busy) "Saving…" else "Use this folder",
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                ) { save() }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(
    crumbs: List<FolderPick.Crumb>,
    onCrumb: (FolderPick.Crumb) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { index, crumb ->
            if (index > 0) Text("/", color = Dim, fontSize = 14.sp)
            Pill(crumb.label) { onCrumb(crumb) }
        }
    }
}

@Composable
private fun FolderTreeRow(
    name: String,
    depth: Int,
    open: Boolean,
    waiting: Boolean,
    chosen: Boolean,
    onExpand: () -> Unit,
    onSelect: () -> Unit,
) {
    val mark = when {
        waiting -> "…"
        open -> "▾"
        else -> "▸"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FocusCard(
            onClick = onExpand,
            modifier = Modifier.padding(start = (12 * depth).dp),
            shape = TreeChevronShape,
        ) {
            Text(
                mark,
                color = Sky,
                fontSize = 18.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            )
        }
        FocusCard(
            onClick = onSelect,
            modifier = Modifier.weight(1f),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name,
                    color = if (chosen) Sky else Mist,
                    fontSize = 18.sp,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

private val TreeChevronShape = RoundedCornerShape(12.dp)