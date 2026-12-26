package com.kampungchat.kcapps;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.net.ssl.SSLSocketFactory;

public class MainActivity extends Activity {
    static final int PINK = 0xFFFF2E88, BLACK = 0xFF111111, WHITE = 0xFFFFFFFF;
    static final int GREY = 0xFFF5F5F7, DGREY = 0xFF666666;
    String host = "irc.kampungchat.org", channel = "#kampung", myNick = "", password = "";
    Socket socket; PrintWriter out; volatile boolean connected = false;
    Handler ui = new Handler(Looper.getMainLooper());
    FrameLayout content; LinearLayout chatPage, radioPage, connectBox, chatBox, nickPanel;
    Button tabChat, tabRadio; EditText nickIn, passIn, msgIn, searchIn;
    CheckBox sslBox; TextView chatText, topicText, chanText, nickCount;
    ScrollView chatScroll, nickScroll; LinearLayout nickList;
    WebView radioWeb; boolean radioLoaded = false;
    Map<String, Character> users = new HashMap<>();
    Set<String> away = new HashSet<>(), ignored = new HashSet<>();
    PowerManager.WakeLock wake;

    int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density); }
    TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size);
        t.setTextColor(color); if (bold) t.setTypeface(null, Typeface.BOLD); return t;
    }
    Button btn(String s, int bg, int fg) {
        Button b = new Button(this); b.setText(s); b.setTextColor(fg); b.setAllCaps(false);
        GradientDrawableHolder.set(b, bg, dp(12)); return b;
    }
    static class GradientDrawableHolder {
        static void set(View v, int color, int radius) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(color); d.setCornerRadius(radius); v.setBackground(d);
        }
    }
    LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    LinearLayout.LayoutParams lpM(int t, int b) {
        LinearLayout.LayoutParams p = lp(-1, -2); p.setMargins(dp(16), dp(t), dp(16), dp(b)); return p;
    }

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(WHITE);

        // Banner
        LinearLayout banner = new LinearLayout(this); banner.setOrientation(0);
        banner.setBackgroundColor(BLACK); banner.setPadding(dp(16), dp(14), dp(16), dp(14));
        banner.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo = tv("KC", 20, WHITE, true); logo.setGravity(Gravity.CENTER);
        GradientDrawableHolder.set(logo, PINK, dp(28));
        banner.addView(logo, lp(dp(52), dp(52)));
        LinearLayout bt = new LinearLayout(this); bt.setOrientation(1); bt.setPadding(dp(12), 0, 0, 0);
        bt.addView(tv("KampungChat", 24, WHITE, true));
        bt.addView(tv("IRC NETWORK  •  KCFM", 12, PINK, true));
        banner.addView(bt);
        root.addView(banner, lp(-1, -2));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        buildChatPage(); buildRadioPage(); buildNickPanel();
        content.addView(chatPage); content.addView(radioPage); content.addView(nickPanel);
        radioPage.setVisibility(View.GONE); nickPanel.setVisibility(View.GONE);

        // Bottom navigation
        LinearLayout nav = new LinearLayout(this); nav.setOrientation(0);
        nav.setBackgroundColor(BLACK); nav.setPadding(dp(12), dp(8), dp(12), dp(8));
        tabChat = btn("💬  Chat", PINK, WHITE); tabRadio = btn("📻  Radio", BLACK, WHITE);
        tabChat.setOnClickListener(v -> showTab(true));
        tabRadio.setOnClickListener(v -> showTab(false));
        nav.addView(tabChat, new LinearLayout.LayoutParams(0, dp(52), 1));
        nav.addView(tabRadio, new LinearLayout.LayoutParams(0, dp(52), 1));
        root.addView(nav, lp(-1, -2));
        setContentView(root);
    }

    void showTab(boolean chat) {
        chatPage.setVisibility(chat ? View.VISIBLE : View.GONE);
        radioPage.setVisibility(chat ? View.GONE : View.VISIBLE);
        GradientDrawableHolder.set(tabChat, chat ? PINK : BLACK, dp(12));
        GradientDrawableHolder.set(tabRadio, chat ? BLACK : PINK, dp(12));
        if (!chat && !radioLoaded) { radioLoaded = true; radioWeb.loadUrl("https://stream.kcfm.org"); }
    }

    void buildChatPage() {
        chatPage = new LinearLayout(this); chatPage.setOrientation(1); chatPage.setBackgroundColor(GREY);

        // Connect form, center dalam card
        ScrollView cs = new ScrollView(this);
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(1);
        wrap.setGravity(Gravity.CENTER); wrap.setPadding(0, dp(28), 0, dp(20));
        connectBox = new LinearLayout(this); connectBox.setOrientation(1);
        connectBox.setBackgroundColor(WHITE); connectBox.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawableHolder.set(connectBox, WHITE, dp(18));
        connectBox.addView(tv("Join #kampung", 22, BLACK, true));
        connectBox.addView(tv("Masukkan nick untuk connect", 14, DGREY, false));
        nickIn = new EditText(this); nickIn.setHint("Nickname");
        nickIn.setText(getSharedPreferences("kc", 0).getString("nick", ""));
        passIn = new EditText(this); passIn.setHint("Password (optional)");
        passIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        sslBox = new CheckBox(this); sslBox.setText("SSL connection"); sslBox.setChecked(true);
        Button connect = btn("CONNECT", PINK, WHITE);
        connect.setOnClickListener(v -> startConnect());
        connectBox.addView(nickIn, lpM(14, 6)); connectBox.addView(passIn, lpM(0, 6));
        connectBox.addView(sslBox, lpM(0, 10)); connectBox.addView(connect, lpM(0, 0));
        LinearLayout.LayoutParams cardLp = lp(-1, -2); cardLp.setMargins(dp(20), 0, dp(20), 0);
        wrap.addView(connectBox, cardLp);

        TextView info = tv("You are connecting to default server irc.kampungchat.org\nPort 6667  •  SSL 6697  •  Autojoin channel #kampung", 13, DGREY, false);
        info.setGravity(Gravity.CENTER); wrap.addView(info, lpM(18, 0));
        wrap.addView(websiteSection(), lpM(22, 0));
        TextView foot = tv("KampungChat Apps  •  Version 4.1", 12, DGREY, false);
        foot.setGravity(Gravity.CENTER); wrap.addView(foot, lpM(18, 0));
        cs.addView(wrap); chatPage.addView(cs, new LinearLayout.LayoutParams(-1, 0, 1));

        // Chat screen
        chatBox = new LinearLayout(this); chatBox.setOrientation(1); chatBox.setBackgroundColor(WHITE);
        chatBox.setVisibility(View.GONE);
        LinearLayout head = new LinearLayout(this); head.setOrientation(0);
        head.setBackgroundColor(BLACK); head.setPadding(dp(14), dp(10), dp(10), dp(10));
        head.setGravity(Gravity.CENTER_VERTICAL);
        chanText = tv("KampungChat:#kampung", 17, WHITE, true);
        head.addView(chanText, new LinearLayout.LayoutParams(0, -2, 1));
        Button usersBtn = btn("👥 Users", PINK, WHITE);
        usersBtn.setOnClickListener(v -> { rebuildNickList(); nickPanel.setVisibility(View.VISIBLE); });
        head.addView(usersBtn, lp(dp(104), dp(44)));
        chatBox.addView(head, lp(-1, -2));
        topicText = tv("", 13, BLACK, false); topicText.setBackgroundColor(0xFFFFE3EF);
        topicText.setPadding(dp(14), dp(8), dp(14), dp(8)); topicText.setMaxLines(2);
        topicText.setEllipsize(TextUtils.TruncateAt.END);
        chatBox.addView(topicText, lp(-1, -2));
        chatScroll = new ScrollView(this);
        chatText = tv("", 15, BLACK, false); chatText.setPadding(dp(12), dp(10), dp(12), dp(10));
        chatText.setTextIsSelectable(true);
        chatScroll.addView(chatText);
        chatBox.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout inputRow = new LinearLayout(this); inputRow.setOrientation(0);
        inputRow.setPadding(dp(8), dp(8), dp(8), dp(8)); inputRow.setBackgroundColor(GREY);
        msgIn = new EditText(this); msgIn.setHint("Message #kampung"); msgIn.setSingleLine(true);
        Button send = btn("Send", PINK, WHITE);
        send.setOnClickListener(v -> sendMessage());
        msgIn.setOnEditorActionListener((v, a, e) -> { sendMessage(); return true; });
        inputRow.addView(msgIn, new LinearLayout.LayoutParams(0, dp(50), 1));
        inputRow.addView(send, lp(dp(84), dp(50)));
        chatBox.addView(inputRow, lp(-1, -2));
        chatPage.addView(chatBox, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    LinearLayout websiteSection() {
        LinearLayout s = new LinearLayout(this); s.setOrientation(1);
        s.setBackgroundColor(BLACK); s.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawableHolder.set(s, BLACK, dp(16));
        s.addView(tv("VISIT OFFICIAL WEBSITE", 11, PINK, true));
        s.addView(tv("kampungchat.org", 20, WHITE, true));
        s.addView(tv("News, community & official info", 13, 0xFFCCCCCC, false));
        s.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://kampungchat.org"))));
        return s;
    }

    void buildRadioPage() {
        radioPage = new LinearLayout(this); radioPage.setOrientation(1); radioPage.setBackgroundColor(GREY);
        LinearLayout head = new LinearLayout(this); head.setOrientation(1);
        head.setPadding(dp(20), dp(18), dp(20), dp(8));
        head.addView(tv("OFFICIAL SERVICE  •  stream.kcfm.org", 11, PINK, true));
        head.addView(tv("KCFM Official Radio", 24, BLACK, true));
        radioPage.addView(head, lp(-1, -2));
        radioWeb = new WebView(this);
        WebSettings ws = radioWeb.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        radioWeb.setWebViewClient(new WebViewClient());
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-1, 0, 1);
        wp.setMargins(dp(16), dp(8), dp(16), dp(8));
        GradientDrawableHolder.set(radioWeb, WHITE, dp(18));
        radioPage.addView(radioWeb, wp);
        radioPage.addView(websiteSection(), lpM(6, 12));
    }

    void buildNickPanel() {
        nickPanel = new LinearLayout(this); nickPanel.setOrientation(1);
        nickPanel.setBackgroundColor(WHITE); nickPanel.setElevation(dp(12));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams((int)(getResources().getDisplayMetrics().widthPixels * 0.82), -1);
        p.gravity = Gravity.RIGHT; nickPanel.setLayoutParams(p);
        LinearLayout head = new LinearLayout(this); head.setOrientation(0);
        head.setBackgroundColor(BLACK); head.setPadding(dp(16), dp(14), dp(10), dp(14));
        head.setGravity(Gravity.CENTER_VERTICAL);
        nickCount = tv("0 users", 18, WHITE, true);
        head.addView(nickCount, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = btn("✕", PINK, WHITE);
        close.setOnClickListener(v -> nickPanel.setVisibility(View.GONE));
        head.addView(close, lp(dp(46), dp(46)));
        nickPanel.addView(head, lp(-1, -2));
        searchIn = new EditText(this); searchIn.setHint("Search nick");
        searchIn.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) { rebuildNickList(); }
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
        });
        nickPanel.addView(searchIn, lpM(10, 6));
        nickScroll = new ScrollView(this); nickList = new LinearLayout(this);
        nickList.setOrientation(1); nickScroll.addView(nickList);
        nickPanel.addView(nickScroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    void rebuildNickList() {
        if (nickList == null) return;
        nickList.removeAllViews();
        nickCount.setText(users.size() + " users");
        String q = searchIn.getText().toString().toLowerCase();
        char[] order = {'~','&','@','%','+',0};
        String[] labels = {"Owners","Administrators","Operators","Half-Operators","Voiced","Users"};
        for (int i = 0; i < order.length; i++) {
            List<String> group = new ArrayList<>();
            for (Map.Entry<String, Character> e : users.entrySet())
                if (e.getValue() == order[i] && e.getKey().toLowerCase().contains(q)) group.add(e.getKey());
            Collections.sort(group, String.CASE_INSENSITIVE_ORDER);
            if (group.isEmpty()) continue;
            TextView h = tv(labels[i] + "  —  " + group.size(), 13, PINK, true);
            h.setPadding(dp(16), dp(14), dp(16), dp(6)); h.setBackgroundColor(GREY);
            nickList.addView(h, lp(-1, -2));
            for (String nick : group) {
                boolean isAway = away.contains(nick.toLowerCase());
                String prefix = order[i] == 0 ? "" : "" + order[i];
                TextView row = tv((isAway ? "🔴 " : "🟢 ") + prefix + nick, 16, BLACK, false);
                row.setPadding(dp(18), dp(11), dp(16), dp(11));
                row.setOnClickListener(v -> nickMenu(nick));
                nickList.addView(row, lp(-1, -2));
            }
        }
    }

    void nickMenu(String nick) {
        new AlertDialog.Builder(this).setTitle(nick)
            .setItems(new String[]{"User information", "Ignore user", "Direct messages"}, (d, w) -> {
                if (w == 0) { sendRaw("WHOIS " + nick); nickPanel.setVisibility(View.GONE); }
                if (w == 1) { ignored.add(nick.toLowerCase()); append("*", nick + " ignored"); }
                if (w == 2) { msgIn.setText("/msg " + nick + " "); msgIn.setSelection(msgIn.length());
                    nickPanel.setVisibility(View.GONE); }
            }).show();
    }

    void append(String nick, String msg) {
        ui.post(() -> {
            String time = new SimpleDateFormat("HH:mm").format(new Date());
            chatText.append(time + "  <" + nick + ">  " + msg + "\n");
            chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        });
    }
    void sys(String msg) { append("*", msg); }

    void startConnect() {
        myNick = nickIn.getText().toString().trim();
        password = passIn.getText().toString();
        if (myNick.isEmpty()) { Toast.makeText(this, "Isi nick dulu", Toast.LENGTH_SHORT).show(); return; }
        getSharedPreferences("kc", 0).edit().putString("nick", myNick).apply();
        boolean ssl = sslBox.isChecked();
        connectBox.getParent(); // connect form kekal, chat tunjuk lepas connected
        new Thread(() -> {
            try {
                socket = ssl ? SSLSocketFactory.getDefault().createSocket(host, 6697)
                             : new Socket(host, 6667);
                out = new PrintWriter(new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), "UTF-8")), true);
                connected = true;
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kc:irc"); wake.acquire();
                sendRaw("NICK " + myNick);
                sendRaw("USER " + myNick + " 0 * :KampungChat Apps");
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                String line;
                while ((line = in.readLine()) != null) handle(line);
            } catch (Exception e) { sys("Disconnected: " + e.getMessage()); }
            connected = false;
        }).start();
        Toast.makeText(this, "Connecting...", Toast.LENGTH_SHORT).show();
    }

    void sendRaw(String s) { if (out != null) { out.print(s + "\r\n"); out.flush(); } }

    void sendMessage() {
        String text = msgIn.getText().toString().trim();
        if (text.isEmpty() || !connected) return;
        msgIn.setText("");
        if (text.startsWith("/msg ")) {
            String[] p = text.split(" ", 3);
            if (p.length == 3) { sendRaw("PRIVMSG " + p[1] + " :" + p[2]); append(myNick + " → " + p[1], p[2]); }
        } else if (text.startsWith("/me ")) {
            String a = text.substring(4);
            sendRaw("PRIVMSG " + channel + " :\u0001ACTION " + a + "\u0001");
            append("*", myNick + " " + a);
        } else if (text.startsWith("/")) {
            sendRaw(text.substring(1));
        } else {
            sendRaw("PRIVMSG " + channel + " :" + text);
            append(myNick, text); // local echo, ni fix bug taip tak keluar
        }
    }

    String nickOf(String prefix) { int i = prefix.indexOf('!'); return i > 0 ? prefix.substring(1, i) : prefix; }

    void handle(String line) {
        if (line.startsWith("PING")) { sendRaw("PONG" + line.substring(4)); return; }
        String[] parts = line.split(" ", 4);
        if (parts.length < 2) return;
        String from = nickOf(parts[0]), cmd = parts[1];
        String rest = parts.length > 3 ? parts[3] : "";
        String trailing = line.contains(" :") ? line.substring(line.indexOf(" :") + 2) : "";

        if (cmd.equals("001")) {
            if (!password.isEmpty()) sendRaw("PRIVMSG NickServ :IDENTIFY " + password);
            sendRaw("JOIN " + channel);
            ui.post(() -> {
                ((View) connectBox.getParent().getParent()).setVisibility(View.GONE);
                chatBox.setVisibility(View.VISIBLE);
            });
            sys("Connected to " + host);
        } else if (cmd.equals("332")) {
            ui.post(() -> topicText.setText(trailing));
        } else if (cmd.equals("353")) {
            for (String n : trailing.split(" ")) {
                if (n.isEmpty()) continue;
                char pre = "~&@%+".indexOf(n.charAt(0)) >= 0 ? n.charAt(0) : 0;
                users.put(pre == 0 ? n : n.substring(1), pre);
            }
            ui.post(this::rebuildNickList);
        } else if (cmd.equals("JOIN")) {
            users.putIfAbsent(from, (char)0); sys(from + " joined"); ui.post(this::rebuildNickList);
        } else if (cmd.equals("PART") || cmd.equals("QUIT")) {
            users.remove(from); sys(from + " left"); ui.post(this::rebuildNickList);
        } else if (cmd.equals("NICK")) {
            Character pre = users.remove(from); users.put(trailing, pre == null ? (char)0 : pre);
            if (from.equals(myNick)) myNick = trailing;
            sys(from + " is now " + trailing); ui.post(this::rebuildNickList);
        } else if (cmd.equals("MODE")) {
            sendRaw("NAMES " + channel);
        } else if (cmd.equals("AWAY")) {
            if (trailing.isEmpty()) away.remove(from.toLowerCase()); else away.add(from.toLowerCase());
            ui.post(this::rebuildNickList);
        } else if (cmd.equals("301")) {
            String[] p = rest.split(" "); if (p.length > 0) away.add(p[0].toLowerCase());
        } else if (cmd.equals("PRIVMSG") || cmd.equals("NOTICE")) {
            if (ignored.contains(from.toLowerCase())) return;
            if (trailing.startsWith("\u0001ACTION"))
                append("*", from + " " + trailing.replace("\u0001ACTION", "").replace("\u0001", "").trim());
            else append(from, trailing);
        } else if (cmd.matches("31[12789]|318|319|330")) {
            sys(trailing.isEmpty() ? rest : trailing);
        } else if (cmd.equals("433")) {
            myNick = myNick + "_"; sendRaw("NICK " + myNick); sys("Nick in use, tukar ke " + myNick);
        }
    }
}
