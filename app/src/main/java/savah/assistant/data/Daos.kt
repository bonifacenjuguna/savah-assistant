package savah.assistant.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/*
 * The questions the app may ask each table. These methods are plain (not suspend): call them off the main thread
 * (Dispatchers.IO). Room refuses to run on the main thread, on purpose: a slow query must never freeze the screen.
 * Sorting is done in Kotlin (TaskRules.order), not here, so the unit tests can prove it.
 */

@Dao
interface TaskDao {
    @Insert fun insert(task: TaskEntity): Long
    @Query("SELECT * FROM tasks ORDER BY id") fun all(): List<TaskEntity>
    @Query("SELECT * FROM tasks WHERE id = :id") fun get(id: Long): TaskEntity?
    @Query("UPDATE tasks SET done = :done, updated_at = :now WHERE id = :id") fun setDone(id: Long, done: Boolean, now: Long): Int
    /** Step 2.2: writes every editable field of one task. The repository passes the old value for what the caller did not change. */
    @Query("UPDATE tasks SET title = :title, notes = :notes, done = :done, due_at = :dueAt, updated_at = :now WHERE id = :id")
    fun update(id: Long, title: String, notes: String, done: Boolean, dueAt: Long?, now: Long): Int
    @Query("DELETE FROM tasks WHERE id = :id") fun delete(id: Long): Int
    @Query("DELETE FROM tasks WHERE done = 1") fun deleteDone(): Int
    @Query("SELECT COUNT(*) FROM tasks") fun count(): Int
}

@Dao
interface NoteDao {
    @Insert fun insert(note: NoteEntity): Long
    @Query("SELECT * FROM notes ORDER BY id DESC") fun all(): List<NoteEntity>
    @Query("SELECT * FROM notes WHERE id = :id") fun get(id: Long): NoteEntity?
    @Query("DELETE FROM notes WHERE id = :id") fun delete(id: Long): Int
    @Query("SELECT COUNT(*) FROM notes") fun count(): Int
}

@Dao
interface ReminderDao {
    @Insert fun insert(reminder: ReminderEntity): Long
    @Query("SELECT * FROM reminders ORDER BY remind_at") fun all(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE id = :id") fun get(id: Long): ReminderEntity?
    @Query("DELETE FROM reminders WHERE id = :id") fun delete(id: Long): Int
    /** 1 only for the first caller, so a reminder is never shown twice. */
    @Query("UPDATE reminders SET done = 1 WHERE id = :id AND done = 0") fun claim(id: Long): Int
    @Query("SELECT COUNT(*) FROM reminders") fun count(): Int
}

@Dao
interface ActionDao {
    /** Returns the row id, or -1 when a row with that id already exists (ignored, never overwritten: moving the old file twice is harmless). */
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insert(row: ActionEntity): Long
    @Query("SELECT * FROM action_log ORDER BY id DESC LIMIT :limit") fun newest(limit: Int): List<ActionEntity>
    @Query("SELECT * FROM action_log WHERE id = :id") fun get(id: Long): ActionEntity?
    @Query("SELECT COUNT(*) FROM action_log") fun count(): Int
    @Query("DELETE FROM action_log") fun clear(): Int
    /** Keeps only the newest [keep] rows. */
    @Query("DELETE FROM action_log WHERE id NOT IN (SELECT id FROM action_log ORDER BY id DESC LIMIT :keep)") fun trimTo(keep: Int): Int
}
