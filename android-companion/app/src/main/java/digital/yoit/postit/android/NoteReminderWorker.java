package digital.yoit.postit.android;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

public class NoteReminderWorker extends Worker {
    static final String KEY_USER_ID = "user_id";
    static final String KEY_NOTE_ID = "note_id";
    static final String KEY_REMINDER_AT = "reminder_at";
    static final String KEY_TITLE = "title";
    static final String KEY_BODY = "body";
    private static final String CHANNEL_ID = "yoit_reminders";

    public NoteReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        String userId = getInputData().getString(KEY_USER_ID);
        String noteId = getInputData().getString(KEY_NOTE_ID);
        String expectedReminder = getInputData().getString(KEY_REMINDER_AT);
        if (userId == null || noteId == null || expectedReminder == null) return Result.success();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || !userId.equals(user.getUid())) return Result.success();
        try {
            DocumentReference reference = FirebaseFirestore.getInstance()
                .collection("users").document(userId).collection("notes").document(noteId);
            DocumentSnapshot snapshot = Tasks.await(reference.get());
            if (!snapshot.exists() || snapshot.get("deletedAt") != null || snapshot.get("reminderFiredAt") != null) return Result.success();
            if (!expectedReminder.equals(snapshot.getString("reminderAt"))) return Result.success();
            if (!canNotify()) return Result.success();
            String title = text(snapshot.getString("title"), getInputData().getString(KEY_TITLE), "YoIt");
            String body = text(getInputData().getString(KEY_BODY), "ถึงเวลาเปิด post-it แล้ว");
            notifyUser(noteId, title, body);
            Map<String, Object> updates = new HashMap<>();
            updates.put("reminderFiredAt", Instant.now().toString());
            updates.put("updatedAt", System.currentTimeMillis());
            Tasks.await(reference.update(updates));
            return Result.success();
        } catch (Exception error) {
            return Result.retry();
        }
    }

    private boolean canNotify() {
        return Build.VERSION.SDK_INT < 33
            || getApplicationContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void notifyUser(String noteId, String title, String body) {
        Context context = getApplicationContext();
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "การแจ้งเตือน YoIt", NotificationManager.IMPORTANCE_DEFAULT));
        Intent intent = new Intent(context, NoteEditorActivity.class);
        intent.putExtra(NoteEditorActivity.EXTRA_NOTE_ID, noteId);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            context, noteId.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification notification = new Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_yoit)
            .setColor(0xFFFF735C)
            .setContentTitle("YoIt · " + title)
            .setContentText(body)
            .setStyle(new Notification.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build();
        manager.notify(noteId.hashCode() & 0x7fffffff, notification);
    }

    private static String text(String... values) {
        for (String value : values) if (value != null && !value.trim().isEmpty()) return value.trim();
        return "YoIt";
    }
}
