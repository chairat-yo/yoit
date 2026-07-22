package digital.yoit.postit.android;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Set;
import java.util.concurrent.TimeUnit;

public class YoItSyncWorker extends Worker {
    public YoItSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return Result.success();
        Context context = getApplicationContext();
        Set<String> ids = WidgetStore.selected(context);
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        try {
            for (String id : ids) {
                DocumentSnapshot document = Tasks.await(
                    db.collection("users").document(user.getUid()).collection("notes").document(id).get(),
                    20,
                    TimeUnit.SECONDS
                );
                if (document.exists() && document.get("deletedAt") == null) {
                    WidgetStore.cache(context, document);
                } else {
                    WidgetStore.setSelected(context, id, false);
                }
            }
            WidgetStore.updateWidgets(context);
            return Result.success();
        } catch (Exception error) {
            return Result.retry();
        }
    }
}

