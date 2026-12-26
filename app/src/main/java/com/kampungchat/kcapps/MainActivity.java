package com.kampungchat.kcapps;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements IrcService.Listener {

    private final int GOLD = Color.parseColor("#D4AF37");
    private final int DARK = Color.parseColor("#1A1A1A");

    private LinearLayout formLayout;
    private LinearLayout chatLayout;
    private EditText nickInput;
    private EditText passInput;
    private EditText msgInput;
    private CheckBox sslCheck;
    private TextView logView;
    private ScrollView scrollView;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("kc", MODE_PRIVATE);

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(36, 36, 36, 24);

        TextView header = new TextView(this);
        header.setText("KampungChat IRC Network");
        header.setTextColor(GOLD);
        header.setTextSize(22);
        header.setTypeface(null, Typeface.BOLD);
        header.setGravity(Gravity.CENTER);
        root.addView(header);

        TextView sub = new TextView(this);
        sub.setText("irc.kampungchat.org  •  #kampung");
        sub.setTextColor(Color.GRAY);
        sub.setTextSize(13);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 8, 0, 28);
        root.addView(sub);

        formLayout = new LinearLayout(this);
        formLayout.setOrientation(LinearLayout.VERTICAL);

        nickInput = makeInput("Nickname");
        nickInput.setText(prefs.getString("nick", ""));
        formLayout.addView(nickInput);

        passInput = makeInput("Password (optional, NickServ)");
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        formLayout.addView(passInput);

        sslCheck = new CheckBox(this);
        sslCheck.setText("SSL (port 6697)");
        sslCheck.setTextColor(Color.WHITE);
        sslCheck.setChecked(prefs.getBoolean("ssl", false));
        sslCheck.setPadding(0, 16, 0, 16);
        formLayout.addView(sslCheck);

        Button connectBtn = makeGoldButton("CONNECT");
        connectBtn.setOnClickListener(v -> connect());
        formLayout.addView(connectBtn);

        TextView hint = new TextView(this);
        hint.setText("Server is fixed to irc.kampungchat.org\nYou will auto join #kampung");
        hint.setTextColor(Color.GRAY);
        hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 24, 0, 0);
        formLayout.addView(hint);

        root.addView(formLayout);

        chatLayout = new LinearLayout(this);
        chatLayout.setOrientation(LinearLayout.VERTICAL);
        chatLayout.setVisibility(View.GONE);
        chatLayout.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        Button usersBtn = makeGoldButton("Users");
        usersBtn.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        usersBtn.setOnClickListener(v -> showUsers());
        topRow.addView(usersBtn);

        Button discBtn = makeGoldButton("Disconnect");
        LinearLayout.LayoutParams discLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        discLp.setMargins(16, 0, 0, 0);
        discBtn.setLayoutParams(discLp);
        discBtn.setOnClickListener(v -> {
            IrcService.stop(this);
            showForm();
        });
        topRow.addView(discBtn);
        chatLayout.addView(topRow);

        scrollView = new ScrollView(this);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        scrollView.setBackgroundColor(DARK);
        logView = new TextView(this);
        logView.setTextColor(Color.WHITE);
        logView.setTextSize(14);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(20, 20, 20, 20);
        logView.setTextIsSelectable(true);
        scrollView.addView(logView);
        chatLayout.addView(scrollView);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setPadding(0, 16, 0, 0);
        msgInput = makeInput("Type message or /command");
        msgInput.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        inputRow.addView(msgInput);

        Button sendBtn = makeGoldButton("Send");
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sendLp.setMargins(16, 0, 0, 0);
        sendBtn.setLayoutParams(sendLp);
        sendBtn.setOnClickListener(v -> send());
        inputRow.addView(sendBtn);
        chatLayout.addView(inputRow);

        root.addView(chatLayout);

        TextView footer = new TextView(this);
        footer.setText("App version 4.0 by Del\n© 2002-2026 KampungChat IRC Network. All rights reserved.");
        footer.setTextColor(Color.GRAY);
        footer.setTextSize(11);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, 24, 0, 0);
        root.addView(footer);

        setContentView(root);
    }

    private EditText makeInput(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.GRAY);
        e.setTextColor(Color.WHITE);
        e.setBackgroundColor(DARK);
        e.setPadding(28, 28, 28, 28);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 20);
        e.setLayoutParams(lp);
        e.setSingleLine(true);
        return e;
    }

    private Button makeGoldButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.BLACK);
        b.setBackgroundColor(GOLD);
        b.setTypeface(null, Typeface.BOLD);
        return b;
    }

    private void connect() {
        String nick = nickInput.getText().toString().trim().replace(" ", "_");
        if (nick.isEmpty()) {
            Toast.makeText(this, "Enter a nickname first", Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit().putString("nick", nick).putBoolean("ssl", sslCheck.isChecked()).apply();
        Intent i = new Intent(this, IrcService.class);
        i.putExtra("nick", nick);
        i.putExtra("password", passInput.getText().toString());
        i.putExtra("ssl", sslCheck.isChecked());
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        showChat();
    }

    private void send() {
        String text = msgInput.getText().toString().trim();
        if (text.isEmpty()) return;
        IrcService.sendChat(text);
        msgInput.setText("");
    }

    private void showUsers() {
        List<String> list;
        synchronized (IrcService.users) { list = new ArrayList<>(IrcService.users); }
        if (list.isEmpty()) {
            Toast.makeText(this, "No user list yet", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] arr = list.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(IrcService.currentChannel + " (" + arr.length + " users)")
                .setItems(arr, (d, which) -> {
                    msgInput.setText("/msg " + arr[which] + " ");
                    msgInput.setSelection(msgInput.getText().length());
                    msgInput.requestFocus();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showChat() {
        formLayout.setVisibility(View.GONE);
        chatLayout.setVisibility(View.VISIBLE);
        synchronized (IrcService.log) { logView.setText(IrcService.log.toString()); }
        scrollToBottom();
    }

    private void showForm() {
        chatLayout.setVisibility(View.GONE);
        formLayout.setVisibility(View.VISIBLE);
    }

    private void scrollToBottom() {
        scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onResume() {
        super.onResume();
        IrcService.listener = this;
        if (IrcService.connected || IrcService.instance != null) showChat();
    }

    @Override
    public void onLine(String line) {
        runOnUiThread(() -> {
            logView.append(line + "\n");
            scrollToBottom();
        });
    }

    @Override
    public void onState(boolean connected) {
        runOnUiThread(() -> {
            if (connected) showChat();
        });
    }
}
