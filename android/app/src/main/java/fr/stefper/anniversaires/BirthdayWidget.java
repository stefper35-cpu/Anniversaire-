package fr.stefper.anniversaires;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Widget d'écran d'accueil : le prochain anniversaire et les deux suivants. */
public class BirthdayWidget extends AppWidgetProvider {

    private static class Next {
        String name; LocalDate date; long days; int age;
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx));
    }

    /** Met à jour tous les widgets posés sur l'écran d'accueil. */
    static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, BirthdayWidget.class));
            if (ids != null && ids.length > 0) for (int id : ids) mgr.updateAppWidget(id, build(ctx));
        } catch (Exception ignored) { }
    }

    private static String when(long d) {
        if (d == 0) return "🎉 Aujourd'hui";
        if (d == 1) return "Demain";
        return "J-" + d;
    }

    private static String whenLong(long d) {
        if (d == 0) return "aujourd'hui";
        if (d == 1) return "demain";
        return "dans " + d + " jours";
    }

    private static RemoteViews build(Context ctx) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        List<Next> list = new ArrayList<>();
        LocalDate today = LocalDate.now();
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(ReminderWorker.PREFS, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(prefs.getString(ReminderWorker.KEY_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || o.optBoolean("example", false)) continue;
                int day = o.optInt("day", 0), month = o.optInt("month", 0);
                if (day < 1 || month < 1 || month > 12) continue;
                int year = o.isNull("year") ? 0 : o.optInt("year", 0);
                LocalDate d = occurrence(day, month, today.getYear());
                if (d.isBefore(today)) d = occurrence(day, month, today.getYear() + 1);
                Next n = new Next();
                n.name = o.optString("name", "?");
                n.date = d;
                n.days = ChronoUnit.DAYS.between(today, d);
                n.age = year > 0 ? d.getYear() - year : 0;
                list.add(n);
            }
        } catch (Exception ignored) { }
        list.sort((a, b) -> Long.compare(a.days, b.days));

        if (list.isEmpty()) {
            v.setTextViewText(R.id.w_name, "Aucun anniversaire");
            v.setTextViewText(R.id.w_date, "Touche pour en ajouter dans l'appli");
            v.setTextViewText(R.id.w_when, "🎈");
            v.setViewVisibility(R.id.w_next1, View.GONE);
            v.setViewVisibility(R.id.w_next2, View.GONE);
            return v;
        }
        Next first = list.get(0);
        v.setTextViewText(R.id.w_name, first.name + (first.age > 0 ? " · " + first.age + " ans" : ""));
        v.setTextViewText(R.id.w_date, first.date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.FRENCH) + " "
                + first.date.getDayOfMonth() + " " + first.date.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH));
        v.setTextViewText(R.id.w_when, when(first.days));
        int[] rows = {R.id.w_next1, R.id.w_next2};
        for (int r = 0; r < rows.length; r++) {
            if (list.size() > r + 1) {
                Next n = list.get(r + 1);
                v.setViewVisibility(rows[r], View.VISIBLE);
                v.setTextViewText(rows[r], "• " + n.name + " — " + n.date.getDayOfMonth() + " "
                        + n.date.getMonth().getDisplayName(TextStyle.SHORT, Locale.FRENCH) + ", " + whenLong(n.days));
            } else {
                v.setViewVisibility(rows[r], View.GONE);
            }
        }
        return v;
    }

    private static LocalDate occurrence(int day, int month, int year) {
        if (month == 2 && day == 29 && !java.time.Year.isLeap(year)) day = 28;
        return LocalDate.of(year, month, day);
    }
}
