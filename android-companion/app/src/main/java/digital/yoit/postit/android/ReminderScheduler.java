package digital.yoit.postit.android;

import android.content.Context;

import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

final class ReminderScheduler {
    private static final String PREFIX = "yoit_reminder_";

    private ReminderScheduler() {}

    static void schedule(Context context, String userId, String noteId, String reminderAt, String title, String body) {
        if (reminderAt == null || reminderAt.trim().isEmpty()) {
            cancel(context, noteId);
            return;
        }
        try {
            long delay = Math.max(0, Instant.parse(reminderAt).toEpochMilli() - System.currentTimeMillis());
            Data input = new Data.Builder()
                .putString(NoteReminderWorker.KEY_USER_ID, userId)
                .putString(NoteReminderWorker.KEY_NOTE_ID, noteId)
                .putString(NoteReminderWorker.KEY_REMINDER_AT, reminderAt)
                .putString(NoteReminderWorker.KEY_TITLE, title)
                .putString(NoteReminderWorker.KEY_BODY, body)
                .build();
            OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(NoteReminderWorker.class)
                .setInputData(input)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .addTag(PREFIX + noteId)
                .build();
            WorkManager.getInstance(context).enqueueUniqueWork(PREFIX + noteId, ExistingWorkPolicy.REPLACE, request);
        } catch (Exception ignored) {
            cancel(context, noteId);
        }
    }

    static void cancel(Context context, String noteId) {
        WorkManager.getInstance(context).cancelUniqueWork(PREFIX + noteId);
    }
}
