package com.x255.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Open tasks first. Every change is saved as it is made. */
@Composable
fun TodoSection(model: AppModel) {
    var text by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf(-1L) }
    var edited by rememberSaveable { mutableStateOf("") }
    var removed by remember { mutableStateOf(emptyList<Todo>()) }
    var clearing by remember { mutableStateOf(false) }
    model.todos.sortedBy { it.done }.forEach { todo ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(todo.done, { done -> model.todos = model.todos.map { if (it.id == todo.id) it.copy(done = done) else it } })
            Text(todo.text, Modifier.weight(1f).clickable { editingId = todo.id; edited = todo.text }.padding(vertical = 8.dp),
                textDecoration = if (todo.done) TextDecoration.LineThrough else null)
            TextButton({ removed = listOf(todo); model.todos = model.todos.filterNot { it.id == todo.id } }) { Text("✕") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("New task") })
        TextButton({
            model.todos = model.todos + Todo(nextId(model.todos.map { it.id }), text.trim())
            text = ""
        }, enabled = text.isNotBlank()) { Text("Add") }
    }
    Row {
        if (model.todos.any { it.done }) TextButton({ clearing = true }) { Text("Clear completed") }
        if (removed.isNotEmpty()) TextButton({
            model.todos = model.todos + removed.filter { old -> model.todos.none { it.id == old.id } }
            removed = emptyList()
        }) { Text("Undo delete") }
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        text = { Text("Delete all completed tasks?") },
        confirmButton = {
            TextButton({
                removed = model.todos.filter { it.done }
                model.todos = model.todos.filterNot { it.done }
                clearing = false
            }) { Text("Delete") }
        },
        dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } }
    )
    if (model.todos.any { it.id == editingId }) AlertDialog(
        onDismissRequest = { editingId = -1L },
        title = { Text("Edit task") },
        text = { OutlinedTextField(edited, { edited = it }, label = { Text("Task") }) },
        confirmButton = {
            TextButton({
                model.todos = model.todos.map { if (it.id == editingId) it.copy(text = edited.trim()) else it }
                editingId = -1L
            }, enabled = edited.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton({ editingId = -1L }) { Text("Cancel") } }
    )
}

/** Leaving the editor with Back saves; only Cancel discards. The draft survives rotation. */
@Composable
fun NotesSection(model: AppModel) {
    var editingId by rememberSaveable { mutableStateOf(-1L) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    fun open(note: Note) { editingId = note.id; title = note.title; body = note.body }
    fun others() = model.notes.filterNot { it.id == editingId }
    fun save() {
        val old = model.notes.find { it.id == editingId }
        val changed = old == null || old.title != title.trim() || old.body != body
        if (changed && (title.isNotBlank() || body.isNotBlank()))
            model.notes = others() + Note(editingId, title.trim(), body, System.currentTimeMillis())
        editingId = -1L
    }
    model.notes.sortedByDescending { it.updated }.forEach { note ->
        Column(Modifier.fillMaxWidth().clickable { open(note) }.padding(vertical = 4.dp)) {
            Text(note.title.ifBlank { "Untitled" })
            if (note.body.isNotBlank()) Text(note.body, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    TextButton({ open(Note(nextId(model.notes.map { it.id }), "")) }) { Text("New note") }
    if (editingId >= 0 && !deleting) AlertDialog(
        onDismissRequest = { save() },
        confirmButton = { TextButton({ save() }) { Text("Save") } },
        dismissButton = {
            Row {
                if (model.notes.any { it.id == editingId }) TextButton({ deleting = true }) { Text("Delete") }
                TextButton({ editingId = -1L }) { Text("Cancel") }
            }
        },
        text = {
            Column {
                OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Title") })
                OutlinedTextField(body, { body = it }, Modifier.heightIn(min = 120.dp, max = 260.dp), label = { Text("Note") })
            }
        }
    )
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        text = { Text("Delete this note?") },
        confirmButton = {
            TextButton({ model.notes = others(); deleting = false; editingId = -1L }) { Text("Delete") }
        },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } }
    )
}
