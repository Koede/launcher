package dev.koede.demo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

public class Go extends BroadcastReceiver {
    private static MediaSession session;

    @Override public void onReceive(Context c, Intent in) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("a", "Alerts", NotificationManager.IMPORTANCE_DEFAULT));
        m.createNotificationChannel(new NotificationChannel("q", "Quiet", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, Demo.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent back = PendingIntent.getBroadcast(c, 1, new Intent(c, Go.class).putExtra("what", "none"), PendingIntent.FLAG_MUTABLE);
        String w = in.getStringExtra("what");
        Notification.Builder b = new Notification.Builder(c, "q").setSmallIcon(android.R.drawable.ic_dialog_info).setContentIntent(open);
        switch (w == null ? "" : w) {
            case "message":
                m.notify(1, new Notification.Builder(c, "a").setSmallIcon(android.R.drawable.ic_dialog_email).setContentIntent(open).setAutoCancel(true)
                        .setContentTitle("Mira").setContentText("Running ten minutes late, save me a seat by the window?")
                        .addAction(new Notification.Action.Builder((Icon) null, "Reply", back).addRemoteInput(new RemoteInput.Builder("r").setLabel("Reply to Mira").build()).build())
                        .addAction(new Notification.Action.Builder((Icon) null, "Mark read", back).build()).build());
                break;
            case "timer":
                m.notify(2, b.setContentTitle("Tea").setContentText("Timer").setOngoing(true).setUsesChronometer(true).setChronometerCountDown(true)
                        .setWhen(System.currentTimeMillis() + 272_000).setShowWhen(true).setColor(0xFFFF9F0A)
                        .addAction(new Notification.Action.Builder((Icon) null, "Pause", back).build())
                        .addAction(new Notification.Action.Builder((Icon) null, "+1 min", back).build()).build());
                break;
            case "progress":
                m.notify(3, b.setContentTitle("Downloading dataset").setContentText("1.4 of 2.3 GB").setOngoing(true).setProgress(100, 61, false).setColor(0xFF2F9BFF).build());
                break;
            case "call":
                m.notify(4, b.setContentTitle("Sam").setContentText("Incoming call").setOngoing(true).setCategory(Notification.CATEGORY_CALL)
                        .addAction(new Notification.Action.Builder((Icon) null, "Decline", back).build())
                        .addAction(new Notification.Action.Builder((Icon) null, "Answer", back).build()).build());
                break;
            case "clear":
                m.cancelAll();
                if (session != null) { session.release(); session = null; }
                break;
            case "music":
                Bitmap art = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
                Paint p = new Paint();
                p.setShader(new LinearGradient(0, 0, 300, 300, 0xFFFF6A88, 0xFF6A5BFF, Shader.TileMode.CLAMP));
                new Canvas(art).drawRect(0, 0, 300, 300, p);
                session = new MediaSession(c.getApplicationContext(), "demo");
                session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Low orbit").putString(MediaMetadata.METADATA_KEY_ARTIST, "The Test Tones")
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, 214_000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art).build());
                session.setPlaybackState(new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 71_000, 1).setActions(PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS).build());
                session.setActive(true);
                m.notify(5, b.setContentTitle("Low orbit").setContentText("The Test Tones").setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())).build());
                break;
        }
    }
}
