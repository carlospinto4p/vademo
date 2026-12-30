package com.cpinto.vademo.ui.diagram

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cpinto.vademo.data.BackgroundWrites
import com.cpinto.vademo.data.DiagramClipboard
import com.cpinto.vademo.data.DiagramMoves
import com.cpinto.vademo.data.KbRepository
import com.cpinto.vademo.kb.Diagram
import com.cpinto.vademo.kb.DiagramClip
import com.cpinto.vademo.kb.DiagramDocument
import com.cpinto.vademo.kb.Position
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DiagramState(
    val title: String = "",
    val diagram: Diagram? = null,
    val error: String? = null,
    /** Box id → path of the note its `ref` names, for the boxes whose ref is a note. */
    val notes: Map<String, String> = emptyMap(),
    /** False while the knowledge base waits for a sync conflict to be resolved. */
    val editable: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Why the current diagram is not being saved, in the format's words; empty while it saves normally. */
    val problems: List<String> = emptyList(),
    /** The box an arrow is being drawn from, waiting for a tap on the box it goes to. */
    val connectingFrom: String? = null,
    /** Boxes picked for an action on several at once; dragging one of them moves them all. */
    val selected: Set<String> = emptySet(),
    /** Where boxes were dragged on this phone, as offsets from the layout. Never in the file. */
    val moves: Map<String, Position> = emptyMap(),
    val canPaste: Boolean = false,
    /** Set once the diagram's file has been deleted, so the screen can close. */
    val deleted: Boolean = false,
    /** A one-off message for the snackbar. */
    val message: String? = null
)

/**
 * A diagram on its own screen, and its editing. Each edit is a new
 * [DiagramDocument]; the old ones are the undo history, which starts over
 * whenever the file is read again (undoing past a change
 * made elsewhere would write the older diagram over it).
 *
 * An edit is written to the file 400 ms after the last one. Nothing is written over a file that changed on disk since it was
 * read: a sync may have brought a new version, so the file is read again and
 * the screen says the edit was not saved. Nothing is written while the
 * knowledge base waits for a conflict to be resolved, as with notes.
 */
@HiltViewModel
class DiagramViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: KbRepository,
    private val placesStore: DiagramMoves,
    private val clipboard: DiagramClipboard,
    private val writes: BackgroundWrites
) : ViewModel() {

    val kbName: String = checkNotNull(savedState["kb"])

    /** The diagram's file name, without `.json`. */
    val name: String = checkNotNull(savedState["name"])
    private val kb = repository.knowledgeBase(kbName)

    /** Null when [name] is not a plain file name; then nothing is read or written. */
    private val file = kb.diagramFile(name)

    private val _state = MutableStateFlow(DiagramState(title = name))
    val state: StateFlow<DiagramState> = _state

    private var doc: DiagramDocument? = null
    private val undo = ArrayDeque<DiagramDocument>()
    private val redo = ArrayDeque<DiagramDocument>()

    /** The file's text when last read or written here; different text on disk means something else wrote it. */
    private var seen: String? = null
    private var pendingSave: Job? = null

    /**
     * An edit not yet written. Kept apart from [pendingSave] because the
     * view model's scope, and with it that job, is cancelled before
     * [onCleared] runs.
     */
    private var unsaved = false

    /** The document being edited, for the editors to read fields from. */
    val document: DiagramDocument? get() = doc

    fun load() {
        if (file == null) {
            _state.value = DiagramState(title = name, error = "\"$name\" is not a diagram name.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            // Shown again, back from a note or its tab chosen again, with an edit not yet
            // written: it is written first, or reading the file would drop it.
            if (unsaved) {
                pendingSave?.cancel()
                save()
                unsaved = false
            }
            // An edit made just before this diagram was last closed may still be being written.
            writes.awaitFor(file)
            val moves = placesStore.read(kbName, name)
            _state.update { it.copy(moves = moves, canPaste = clipboard.clip != null) }
            read(message = null)
        }
    }

    private suspend fun read(message: String?) {
        val file = file ?: return
        val editable = !repository.needsChoice(kbName)
        val text = readOrNull(file)
        val (loaded, error) = when (text) {
            null -> null to "the file is missing or could not be opened."

            else -> try {
                DiagramDocument.parse(text) to null
            } catch (e: IllegalArgumentException) {
                null to (e.message ?: e.javaClass.simpleName)
            }
        }
        seen = text
        undo.clear()
        redo.clear()
        // Read again after a sync too, which may have added or removed the notes boxes link to.
        refNotes = emptyMap()
        doc = loaded
        if (loaded != null) {
            resolveRefs(refsOf(loaded.diagram))
            publish(loaded, editable, message)
        } else {
            _state.value = DiagramState(title = name, error = error, message = message)
        }
    }

    private fun readOrNull(file: File): String? = try {
        file.readText()
    } catch (e: IOException) {
        null
    }

    /**
     * Ref path → path of the note it names, or null when it names none. Filled
     * off the main thread when the file is read, and for a ref an edit brings
     * in, so an edit never looks for notes on disk.
     */
    @Volatile private var refNotes: Map<String, String?> = emptyMap()

    private fun refsOf(diagram: Diagram): List<String> = diagram.nodes.mapNotNull { it.ref?.path }

    /** Looks up the refs not yet known, walking the repository at most once. Call off the main thread. */
    private fun resolveRefs(paths: List<String>) {
        val unknown = paths.filter { it !in refNotes }.distinct()
        if (unknown.isEmpty()) return
        val all by lazy { kb.allNotes() }
        refNotes =
            refNotes +
            unknown.associateWith { path -> kb.noteAt(path) { all }?.let(kb::relativePath) }
    }

    private fun notesOf(diagram: Diagram): Map<String, String> = diagram.nodes.mapNotNull { node ->
        val note = node.ref?.path?.let { refNotes[it] } ?: return@mapNotNull null
        node.id to note
    }.toMap()

    private fun publish(
        document: DiagramDocument,
        editable: Boolean = _state.value.editable,
        message: String? = null
    ) {
        val diagram = document.diagram
        val refs = refsOf(diagram)
        if (refs.any { it !in refNotes }) {
            // A ref typed in an edit: its note is found off the main thread and the links follow.
            viewModelScope.launch(Dispatchers.IO) {
                resolveRefs(refs)
                val current = doc ?: return@launch
                _state.update { it.copy(notes = notesOf(current.diagram)) }
            }
        }
        _state.update {
            it.copy(
                title = diagram.title.ifBlank { name },
                diagram = diagram,
                error = null,
                notes = notesOf(diagram),
                editable = editable,
                canUndo = undo.isNotEmpty(),
                canRedo = redo.isNotEmpty(),
                problems = document.problems(),
                message = message ?: it.message
            )
        }
    }

    /** Applies one edit as one undo step, and saves it shortly after. */
    fun edit(change: (DiagramDocument) -> DiagramDocument) {
        val current = doc ?: return
        if (!_state.value.editable) return
        val next = change(current)
        if (next == current) return
        undo.addLast(current)
        if (undo.size > HISTORY) undo.removeFirst()
        redo.clear()
        doc = next
        publish(next)
        scheduleSave()
    }

    /** Like [edit] for an edit that names something new, such as a new box; returns its id. */
    fun <T> editReturning(change: (DiagramDocument) -> Pair<DiagramDocument, T>?): T? {
        var result: T? = null
        edit { current -> change(current)?.also { result = it.second }?.first ?: current }
        return result
    }

    fun undo() = step(from = undo, to = redo)

    fun redo() = step(from = redo, to = undo)

    private fun step(from: ArrayDeque<DiagramDocument>, to: ArrayDeque<DiagramDocument>) {
        val current = doc ?: return
        val target = from.removeLastOrNull() ?: return
        to.addLast(current)
        doc = target
        publish(target)
        scheduleSave()
    }

    fun startConnecting(from: String) =
        _state.update { it.copy(connectingFrom = from, selected = emptySet()) }

    fun cancelConnecting() = _state.update { it.copy(connectingFrom = null) }

    /** Whether a tap now would open a box, rather than end an arrow or add to a selection. */
    val tapOpens: Boolean get() = _state.value.connectingFrom == null &&
        _state.value.selected.isEmpty()

    /**
     * A tap on a box: while an arrow is being drawn it ends the arrow there;
     * while boxes are selected it adds the box to the selection or takes it
     * out; otherwise the box's note opens when it links to one. Returns the
     * note's path to open, if any.
     */
    fun tap(id: String): String? {
        val now = _state.value
        val from = now.connectingFrom
        if (from != null) {
            _state.update { it.copy(connectingFrom = null) }
            if (from != id) editReturning { it.addEdge(from, id) }
            return null
        }
        if (now.selected.isNotEmpty()) {
            _state.update {
                it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id)
            }
            return null
        }
        return now.notes[id]
    }

    // ---- selection --------------------------------------------------------

    fun select(id: String) = _state.update { it.copy(selected = setOf(id), connectingFrom = null) }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    /**
     * Applies [change] to the boxes [ids] as one undo step, then ends any
     * selection. [ids] is passed, not read from the selection, because the
     * same editors also open for one box from its long-press menu.
     */
    fun editBoxes(ids: Set<String>, change: (DiagramDocument, Set<String>) -> DiagramDocument) {
        if (ids.isEmpty()) return
        edit { change(it, ids) }
        clearSelection()
    }

    // ---- dragging (places on this phone only) -----------------------------

    /**
     * Moves the selected boxes by ([dx], [dy]) dp while a finger drags one of
     * them. A box inside a selected group is moved by its group, not twice.
     */
    fun drag(dx: Float, dy: Float) {
        val diagram = _state.value.diagram ?: return
        val parentOf = diagram.nodes.associate { it.id to it.parent }
        val selected = _state.value.selected
        val outer = selected.filter { id ->
            generateSequence(parentOf[id]) { parentOf[it] }.take(diagram.nodes.size).none {
                it in selected
            }
        }
        _state.update { s ->
            val moves = s.moves.toMutableMap()
            for (id in outer) {
                val was = moves[id] ?: Position(0.0, 0.0)
                moves[id] = Position(was.x + dx, was.y + dy)
            }
            s.copy(moves = moves)
        }
    }

    fun dragEnded() = saveMoves()

    /** Tidy: forgets every place dragged on this phone, so the layout places everything again. */
    fun tidy() {
        _state.update { it.copy(moves = emptyMap()) }
        saveMoves()
    }

    private fun saveMoves() {
        if (file == null) return
        val moves = _state.value.moves
        viewModelScope.launch(Dispatchers.IO) { placesStore.write(kbName, name, moves) }
    }

    // ---- cut, copy, paste, duplicate --------------------------------------

    fun copy(ids: Set<String>) {
        val clip = doc?.copy(ids) ?: return
        clipboard.clip = clip
        _state.update {
            it.copy(canPaste = true, selected = emptySet(), message = copied(clip.size))
        }
    }

    fun cut(ids: Set<String>) {
        var clip: DiagramClip? = null
        edit { d -> d.cut(ids)?.also { clip = it.second }?.first ?: d }
        clip?.let { c ->
            clipboard.clip = c
            _state.update {
                it.copy(canPaste = true, selected = emptySet(), message = copied(c.size))
            }
        }
    }

    /** Pastes what was cut or copied, here or in another diagram; the pasted boxes come back selected. */
    fun paste() {
        val clip = clipboard.clip ?: return
        val pasted = editReturning { it.paste(clip) } ?: return
        _state.update { it.copy(selected = pasted) }
    }

    fun duplicate(ids: Set<String>) {
        val copies = editReturning { it.duplicate(ids) } ?: return
        _state.update { it.copy(selected = copies) }
    }

    private fun copied(count: Int) = if (count == 1) "1 box copied" else "$count boxes copied"

    // ---- the diagram as a file --------------------------------------------

    /** Deletes the diagram's file and what this phone kept about it; the screen then closes. */
    fun deleteDiagram() {
        val file = file ?: return
        if (!_state.value.editable) return
        pendingSave?.cancel()
        unsaved = false
        viewModelScope.launch(Dispatchers.IO) {
            file.delete()
            placesStore.forget(kbName, name)
            doc = null
            _state.update { it.copy(deleted = true) }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    private fun scheduleSave() {
        pendingSave?.cancel()
        unsaved = true
        pendingSave = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            save()
            unsaved = false
        }
    }

    private suspend fun save() = withContext(Dispatchers.IO) {
        val file = file ?: return@withContext
        val document = doc ?: return@withContext
        if (document.problems().isNotEmpty()) return@withContext
        // Checked again here, not only on opening: a sync may have stopped on a conflict since.
        // The file is read again, so the screen shows what is on disk and not the edit that was refused.
        if (repository.needsChoice(kbName)) {
            read(message = "Not saved: this knowledge base has a sync conflict to resolve first.")
            return@withContext
        }
        val onDisk = readOrNull(file)
        if (onDisk != seen) {
            read(
                message = "The diagram changed on disk, so your last edit was not saved. It " +
                    "now shows the new version."
            )
            return@withContext
        }
        val text = document.toText()
        if (onDisk == text) return@withContext
        kb.write(file, text)
        seen = text
    }

    override fun onCleared() {
        // A pending edit is written now rather than lost with the screen, off the main thread.
        val file = file ?: return
        if (unsaved) writes.launch(file) { save() }
    }

    private companion object {
        const val HISTORY = 100
        const val SAVE_DELAY_MS = 400L
    }
}
