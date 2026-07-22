package digital.yoit.postit.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class YoItWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        for (int widgetId : widgetIds) update(context, manager, widgetId);
        WorkManager.getInstance(context).enqueue(new OneTimeWorkRequest.Builder(YoItSyncWorker.class).build());
    }

    static void update(Context context, AppWidgetManager manager, int widgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.yoit_widget);
        SharedPreferences prefs = WidgetStore.prefs(context);
        Set<String> selected = WidgetStore.selected(context);
        List<String> titles = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        for (String id : selected) {
            String title = prefs.getString("title_" + id, "").trim();
            String body = prefs.getString("body_" + id, "").trim();
            if (!title.isEmpty()) titles.add(title);
            if (!body.isEmpty()) bodies.add(body);
        }
        if (titles.isEmpty()) {
            views.setTextViewText(R.id.widget_title, "YoIt ✨");
            views.setTextViewText(R.id.widget_body, "เปิดแอปแล้วเลือก post-it ที่อยากแสดงตรงนี้");
        } else {
            views.setTextViewText(R.id.widget_title, String.join("  ·  ", titles));
            views.setTextViewText(R.id.widget_body, String.join("\n\n", bodies));
        }
        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);
        manager.updateAppWidget(widgetId, views);
    }
}

