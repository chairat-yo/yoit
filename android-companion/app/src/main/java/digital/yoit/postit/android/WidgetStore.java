package digital.yoit.postit.android;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Html;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.HashSet;
import java.util.Set;

final class WidgetStore {
    private static final String PREFS = "yoit_widget";
    private static final String SELECTED = "selected_note_ids";

    private WidgetStore() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Set<String> selected(Context context) {
        return new HashSet<>(prefs(context).getStringSet(SELECTED, new HashSet<>()));
    }

    static boolean isSelected(Context context, String id) {
        return selected(context).contains(id);
    }

    static void setSelected(Context context, String id, boolean value) {
        Set<String> ids = selected(context);
        if (value) ids.add(id); else ids.remove(id);
        prefs(context).edit().putStringSet(SELECTED, ids).apply();
    }

    static void cache(Context context, DocumentSnapshot document) {
        String id = document.getId();
        String title = document.getString("title");
        String html = document.getString("html");
        String theme = document.getString("theme");
        String body = Html.fromHtml(html == null ? "" : html, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        prefs(context).edit()
            .putString("title_" + id, title == null ? "ไม่มีชื่อ" : title)
            .putString("body_" + id, body)
            .putString("theme_" + id, theme == null ? "sunny" : theme)
            .apply();
    }

    static void updateWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, YoItWidgetProvider.class);
        int[] ids = manager.getAppWidgetIds(provider);
        for (int id : ids) YoItWidgetProvider.update(context, manager, id);
    }
}

