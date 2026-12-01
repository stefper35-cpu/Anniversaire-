package fr.stefper.anniversaires;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Vérifie chaque matin les anniversaires et envoie une notification. */
public class ReminderWorker extends Worker {

    static final String PREFS = "anniversaires";
    static final String KEY_LIST = "liste";
    static final String KEY_LAST = "dernier_jour";
    private static final String CHANNEL = "rappels";
    private static final int NOTIF_HOUR = 9;

    public ReminderWorker(@NonNull Context ctx, @NonNull WorkerParameters params) {
        super(ctx, params);
    }

    static void schedule(Context ctx) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime next = now.toLocalDate().atTime(NOTIF_HOUR, 0);
        if (!next.isAfter(now)) next = next.plusDays(1);
        long delay = Duration.between(now, next).toMinutes();
        PeriodicWorkRequest req = new PeriodicWorkRequest.Builder(ReminderWorker.class, 24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .build();
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("rappels-quotidiens",
                ExistingPeriodicWorkPolicy.UPDATE, req);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context ctx = getApplicationContext();
        BirthdayWidget.updateAll(ctx); // le widget change de jour
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LocalDate today = LocalDate.now();
        if (today.toString().equals(prefs.getString(KEY_LAST, ""))) return Result.success();

        List<String> lines = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null || o.optBoolean("example", false)) continue;
                int day = o.optInt("day", 0), month = o.optInt("month", 0);
                if (day < 1 || month < 1 || month > 12) continue;
                int remind = o.optInt("remind", 1);
                JSONArray reminds = o.optJSONArray("reminds");
                if (reminds == null && remind < 0) continue; // « Ne pas me prévenir »
                int year = o.isNull("year") ? 0 : o.optInt("year", 0);

                LocalDate next = occurrence(day, month, today.getYear());
                if (next.isBefore(today)) next = occurrence(day, month, today.getYear() + 1);
                long days = ChronoUnit.DAYS.between(today, next);
                boolean hit;
                if (reminds != null) {
                    // Rappels choisis par la personne (plusieurs possibles)
                    hit = false;
                    for (int k = 0; k < reminds.length(); k++) if (reminds.optInt(k, -99) == days) hit = true;
                } else {
                    hit = days == 0 || days == 1 || (remind >= 2 && days == remind);
                }
                if (!hit) continue;

                String when = days == 0 ? "Aujourd'hui" : days == 1 ? "Demain" : "Dans " + days + " jours";
                String age = year > 0 ? " (" + (next.getYear() - year) + " ans)" : "";
                lines.add(when + " : " + o.optString("name", "?") + age);
            }
        } catch (Exception e) {
            return Result.success();
        }

        prefs.edit().putString(KEY_LAST, today.toString()).apply();
        if (!lines.isEmpty()) notify(ctx, lines);
        return Result.success();
    }

    private static LocalDate occurrence(int day, int month, int year) {
        if (month == 2 && day == 29 && !java.time.Year.isLeap(year)) day = 28;
        return LocalDate.of(year, month, day);
    }

    private static void notify(Context ctx, List<String> lines) {
        if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Rappels d'anniversaires",
                    NotificationManager.IMPORTANCE_HIGH));
        }
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String text = String.join("\n", lines);
        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(lines.size() == 1 ? "Anniversaire" : lines.size() + " anniversaires")
                .setContentText(lines.get(0))
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(ctx).notify(1, b.build());
        } catch (SecurityException ignored) { }
    }
}
