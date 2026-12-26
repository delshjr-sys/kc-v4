package com.kampungchat.kcapps;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.SSLSocketFactory;

public class IrcService extends Service {

    public interface Listener {
        void onLine(String line);
        void onState(boolean connected);
    }

    public static IrcService instance;
    public static Listener listener;
    public static boolean connected = false;
    public static String myNick = "";
    public static String currentChannel = "#kampung";
    public static final StringBuilder log = new StringBuilder();
    public static final List<String> users = new ArrayList<>();

    private Socket socket;
    private BufferedWriter out;
    private Thread thread;
    private PowerManager.WakeLock wakeLock;
    private String password = "";
    private boolean useSsl = false;
    private volatile boolean running = false;

    public static void addLog(String s) {
        String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        String line = "[" + time + "] " + s;
        synchronized (log) {
            log.append(line).append("\n");
            if (log.length() > 60000) log.delete(0, log.length() - 60000);
        }
        if (listener != null) listener.onLine(line);
    }

    public static void sendRaw(String s) {
        if (instance != null) instance.write(s);
    }

    public static void sendChat(String text) {
        if (text.startsWith("/")) {
            String[] p = text.split(" ", 3);
            String cmd = p[0].toLowerCase(Locale.ROOT);
            if (cmd.equals("/join") && p.length > 1) {
                currentChannel = p[1].startsWith("#") ? p[1] : "#" + p[1];
                sendRaw("JOIN " + currentChannel);
            } else if (cmd.equals("/part")) {
                sendRaw("PART " + currentChannel);
            } else if (cmd.equals("/nick") && p.length > 1) {
                sendRaw("NICK " + p[1]);
            } else if (cmd.equals("/me") && p.length > 1) {
                String msg = text.substring(4);
                sendRaw("PRIVMSG " + currentChannel + " :\u0001ACTION " + msg + "\u0001");
                addLog("* " + myNick + " " + msg);
            } else if (cmd.equals("/msg") && p.length > 2) {
                sendRaw("PRIVMSG " + p[1] + " :" + p[2]);
                addLog("-> *" + p[1] + "* " + p[2]);
            } else if (cmd.equals("/quit")) {
                sendRaw("QUIT :KampungChat IRC Network");
            } else {
                sendRaw(text.substring(1));
            }
        } else {
            sendRaw("PRIVMSG " + currentChannel + " :" + text);
            addLog("<" + myNick + "> " + text);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            disconnect("Disconnected");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null) {
            myNick = intent.getStringExtra("nick");
            password = intent.getStringExtra("password");
            if (password == null) password = "";
            useSsl = intent.getBooleanExtra("ssl", false);
        }
        instance = this;
        startForegroundNotification();
        if (!running) {
            running = true;
            thread = new Thread(this::connectLoop);
            thread.start();
        }
        return START_STICKY;
    }

    private void startForegroundNotification() {
        String channelId = "irc";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    channelId, "IRC Connection", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);
        Notification n = b.setContentTitle("KampungChat IRC Network")
                .setContentText("Connected to " + currentChannel)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(1, n);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kc-apps:irc");
        wakeLock.acquire();
    }

    private void connectLoop() {
        try {
            int port = useSsl ? 6697 : 6667;
            addLog("Connecting to irc.kampungchat.org:" + port + (useSsl ? " (SSL)" : "") + "...");
            if (useSsl) {
                socket = SSLSocketFactory.getDefault().createSocket("irc.kampungchat.org", port);
            } else {
                socket = new Socket("irc.kampungchat.org", port);
            }
            socket.setSoTimeout(0);
            out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            write("NICK " + myNick);
            write("USER " + myNick + " 0 * :KampungChat IRC Network");

            String line;
            while (running && (line = in.readLine()) != null) {
                handle(line);
            }
        } catch (Exception e) {
            if (running) addLog("Connection error: " + e.getMessage());
        }
        connected = false;
        if (listener != null) listener.onState(false);
        if (running) addLog("Disconnected from server.");
    }

    private synchronized void write(String s) {
        try {
            if (out != null) {
                out.write(s + "\r\n");
                out.flush();
            }
        } catch (Exception ignored) {}
    }

    private void handle(String line) {
        if (line.startsWith("PING")) {
            write("PONG" + line.substring(4));
            return;
        }
        String prefix = "";
        String rest = line;
        if (line.startsWith(":")) {
            int sp = line.indexOf(' ');
            prefix = line.substring(1, sp);
            rest = line.substring(sp + 1);
        }
        String fromNick = prefix.contains("!") ? prefix.substring(0, prefix.indexOf('!')) : prefix;
        String[] parts = rest.split(" ", 4);
        String cmd = parts.length > 0 ? parts[0] : "";

        switch (cmd) {
            case "001":
                connected = true;
                if (listener != null) listener.onState(true);
                addLog("Connected. Welcome, " + myNick + "!");
                if (!password.isEmpty()) write("PRIVMSG NickServ :IDENTIFY " + password);
                write("JOIN #kampung");
                currentChannel = "#kampung";
                break;
            case "433":
                addLog("Nickname " + myNick + " is in use, trying " + myNick + "_");
                myNick = myNick + "_";
                write("NICK " + myNick);
                break;
            case "PRIVMSG": {
                String target = parts.length > 1 ? parts[1] : "";
                String msg = trailing(rest);
                if (msg.startsWith("\u0001ACTION ") && msg.endsWith("\u0001")) {
                    addLog("* " + fromNick + " " + msg.substring(8, msg.length() - 1));
                } else if (target.startsWith("#")) {
                    addLog("<" + fromNick + "> " + msg);
                } else {
                    addLog("*" + fromNick + "* " + msg);
                }
                break;
            }
            case "NOTICE":
                addLog("-" + fromNick + "- " + trailing(rest));
                break;
            case "JOIN":
                if (fromNick.equals(myNick)) {
                    currentChannel = trailing(rest).isEmpty() ? parts[1] : trailing(rest);
                    synchronized (users) { users.clear(); }
                    addLog("You joined " + currentChannel);
                } else {
                    synchronized (users) { if (!users.contains(fromNick)) users.add(fromNick); }
                    addLog(fromNick + " has joined " + currentChannel);
                }
                break;
            case "PART":
                synchronized (users) { users.remove(fromNick); }
                addLog(fromNick + " has left " + currentChannel);
                break;
            case "QUIT":
                synchronized (users) { users.remove(fromNick); }
                addLog(fromNick + " has quit (" + trailing(rest) + ")");
                break;
            case "NICK": {
                String newNick = trailing(rest);
                synchronized (users) {
                    int i = users.indexOf(fromNick);
                    if (i >= 0) users.set(i, newNick);
                }
                if (fromNick.equals(myNick)) myNick = newNick;
                addLog(fromNick + " is now known as " + newNick);
                break;
            }
            case "353": {
                String names = trailing(rest);
                synchronized (users) {
                    for (String n : names.split(" ")) {
                        String clean = n.replaceAll("^[~&@%+]", "");
                        if (!clean.isEmpty() && !users.contains(clean)) users.add(clean);
                    }
                }
                break;
            }
            case "332":
                addLog("Topic: " + trailing(rest));
                break;
            case "372":
            case "375":
            case "376":
                break;
            default:
                if (cmd.matches("\\d{3}")) {
                    String msg = trailing(rest);
                    if (!msg.isEmpty()) addLog(msg);
                }
                break;
        }
    }

    private String trailing(String rest) {
        int i = rest.indexOf(" :");
        return i >= 0 ? rest.substring(i + 2) : "";
    }

    private void disconnect(String msg) {
        running = false;
        connected = false;
        try { write("QUIT :" + msg); } catch (Exception ignored) {}
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (listener != null) listener.onState(false);
    }

    public static void stop(Context ctx) {
        Intent i = new Intent(ctx, IrcService.class);
        i.setAction("STOP");
        ctx.startService(i);
    }

    @Override
    public void onDestroy() {
        disconnect("KampungChat IRC Network");
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
