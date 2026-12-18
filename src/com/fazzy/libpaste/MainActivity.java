package com.fazzy.libpaste;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String GAME_PACKAGE = "com.AnotherAxiom.GorillaTag";
    private static final String SAFETY_PACKAGE = "com.oculus.appsafety";
    private static final String REMOTE_DIR = "/data/local/tmp/libpaste";

    private static final String START_SCRIPT =
            "#!/system/bin/sh\n" +
            "PKG=com.AnotherAxiom.GorillaTag\n" +
            "DIR=/data/local/tmp/libpaste\n" +
            "LOG=$DIR/inject.log\n" +
            "MODE=\"$1\"\n" +
            "PID=\"\"\n" +
            "echo 'Starting LibPaste injector...' > \"$LOG\"\n" +
            "pkill -f \"$DIR/agent.js\" 2>/dev/null\n" +
            "sleep 1\n" +
            "if [ \"$MODE\" = \"wait\" ]; then\n" +
            "  i=0\n" +
            "  while [ $i -lt 90 ]; do\n" +
            "    PID=$(pidof $PKG 2>/dev/null)\n" +
            "    if [ -n \"$PID\" ]; then break; fi\n" +
            "    sleep 1\n" +
            "    i=$((i+1))\n" +
            "  done\n" +
            "  if [ -z \"$PID\" ]; then echo 'Gorilla Tag not running' > \"$LOG\"; exit 1; fi\n" +
            "  sleep 14\n" +
            "fi\n" +
            "PID=$(pidof $PKG 2>/dev/null)\n" +
            "if [ -z \"$PID\" ]; then echo 'Gorilla Tag not running' > \"$LOG\"; exit 1; fi\n" +
            "echo \"Injecting LibPaste into PID $PID\" > \"$LOG\"\n" +
            "exec \"$DIR/frida-inject\" -p \"$PID\" -s \"$DIR/agent.js\" >> \"$LOG\" 2>&1\n";

    private static final String BYPASS_SCRIPT =
            "#!/system/bin/sh\n" +
            "SAFE=com.oculus.appsafety\n" +
            "DIR=/data/local/tmp/libpaste\n" +
            "BLOG=$DIR/bypass.log\n" +
            "echo 'Starting fazzybypass injector...' > \"$BLOG\"\n" +
            "pkill -f \"$DIR/bypass.js\" 2>/dev/null\n" +
            "sleep 1\n" +
            "SPID=$(pidof $SAFE 2>/dev/null)\n" +
            "if [ -z \"$SPID\" ]; then echo \"$SAFE not running\" > \"$BLOG\"; exit 1; fi\n" +
            "echo \"Injecting fazzybypass into $SAFE PID $SPID\" > \"$BLOG\"\n" +
            "exec \"$DIR/frida-inject\" -p \"$SPID\" -s \"$DIR/bypass.js\" >> \"$BLOG\" 2>&1\n";

    private static final String DOWNLOADED_APK_NAME = "LibPasteLoader-update.apk";
    private static final int MAX_NOTES_CHARS = 4000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    // Отдельный поток: запрос root в exec может висеть на подтверждении Magisk,
    // а проверка обновлений должна стартовать сразу при открытии приложения.
    private final ExecutorService updateExec = Executors.newSingleThreadExecutor();
    private TextView statusView;
    private Button manualUpdateBtn;
    private FrameLayout container;
    private View updateOverlay;
    private TextView updateStatusView;
    private Button updateActionBtn;
    private UpdateInfo currentUpdate;
    private long pendingDownloadId = -1L;
    private boolean downloadingUpdate = false;
    private boolean receiverRegistered = false;
    private boolean updateCheckRunning = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(10, 11, 18));
        root.setPadding(dp(48), dp(32), dp(48), dp(32));

        TextView title = new TextView(this);
        title.setText("LibPaste");
        title.setTextColor(Color.rgb(255, 159, 26));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title);

        TextView info = new TextView(this);
        info.setText("Запуск меню и анти-рута прямо из шлема, без ПК.\nНужен root (su) на устройстве. Способ через ПК (start.bat) остался без изменений.");
        info.setTextColor(Color.rgb(200, 204, 220));
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setPadding(0, dp(8), 0, dp(12));
        root.addView(info);

        Button launchBtn = makeButton("Открыть Gorilla Tag + запустить LibPaste");
        launchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchAndInject(); }
        });
        root.addView(launchBtn);

        Button injectBtn = makeButton("Заинжектить LibPaste сейчас (игра уже открыта)");
        injectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { injectNow(); }
        });
        root.addView(injectBtn);

        manualUpdateBtn = makeButton("Проверить обновления");
        manualUpdateBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkForUpdates(true); }
        });
        root.addView(manualUpdateBtn);

        TextView antiTitle = new TextView(this);
        antiTitle.setText("Анти-рут (fazzybypass)");
        antiTitle.setTextColor(Color.rgb(255, 159, 26));
        antiTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        antiTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        antiTitle.setPadding(0, dp(10), 0, dp(2));
        root.addView(antiTitle);

        Button bypassBtn = makeButton("Запустить анти-рут (fazzybypass)");
        bypassBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startBypass(); }
        });
        root.addView(bypassBtn);

        Button checkBtn = makeButton("Проверить");
        checkBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkStatus(); }
        });
        root.addView(checkBtn);

        Button logBtn = makeButton("Показать лог");
        logBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(); }
        });
        root.addView(logBtn);

        ScrollView scroll = new ScrollView(this);
        scroll.setPadding(0, dp(12), 0, 0);
        statusView = new TextView(this);
        statusView.setText("Проверка root...\nЕсли висит — подтверди root-доступ в Magisk.");
        statusView.setTextColor(Color.rgb(225, 230, 240));
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusView.setTypeface(android.graphics.Typeface.MONOSPACE);
        scroll.addView(statusView);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        container = new FrameLayout(this);
        container.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(container);

        IntentFilter downloadFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadReceiver, downloadFilter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(downloadReceiver, downloadFilter);
        }
        receiverRegistered = true;

        checkForUpdates(false);

        exec.execute(new Runnable() {
            @Override public void run() {
                final String out = runSu("id");
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (out.contains("uid=0")) {
                            statusView.setText("Root: OK\nНажми кнопку запуска LibPaste или анти-рута.");
                        } else {
                            statusView.setText("Root (su) не найден или доступ не выдан.\n" + out + "\n\nБез root standalone-запуск невозможен. Способ через ПК (start.bat) работает как раньше.");
                        }
                    }
                });
            }
        });
    }

    private Button makeButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.rgb(44, 46, 68));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void setStatus(final String text) {
        ui.post(new Runnable() {
            @Override public void run() { statusView.setText(text); }
        });
    }

    private void launchAndInject() {
        setStatus("Подготовка файлов и запуск Gorilla Tag...");
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    String prep = prepareFiles();
                    if (!prep.startsWith("rc=0")) {
                        setStatus("Не удалось подготовить файлы:\n" + prep);
                        return;
                    }
                    String start = startRootScript("wait");
                    if (!start.startsWith("rc=0")) {
                        setStatus("Не удалось запустить watcher:\n" + start);
                        return;
                    }
                    final Intent launch = getPackageManager().getLaunchIntentForPackage(GAME_PACKAGE);
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ui.post(new Runnable() {
                            @Override public void run() { startActivity(launch); }
                        });
                    }
                    setStatus("Gorilla Tag запускается. LibPaste заинжектится автоматически примерно через 14 секунд после старта игры.\nЛог: " + REMOTE_DIR + "/inject.log");
                    scheduleLogRefresh(5000);
                } catch (Exception e) {
                    setStatus("Ошибка: " + e);
                }
            }
        });
    }

    private void injectNow() {
        setStatus("Инжект LibPaste в текущий процесс Gorilla Tag...");
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    String prep = prepareFiles();
                    if (!prep.startsWith("rc=0")) {
                        setStatus("Не удалось подготовить файлы:\n" + prep);
                        return;
                    }
                    String start = startRootScript("now");
                    if (!start.startsWith("rc=0")) {
                        setStatus("Не удалось запустить инжект:\n" + start);
                        return;
                    }
                    setStatus("Инжект LibPaste запущен. Лог: " + REMOTE_DIR + "/inject.log");
                    scheduleLogRefresh(2500);
                } catch (Exception e) {
                    setStatus("Ошибка: " + e);
                }
            }
        });
    }

    private void startBypass() {
        setStatus("Подготовка и запуск анти-рута (fazzybypass)...");
        exec.execute(new Runnable() {
            @Override public void run() {
                try {
                    String prep = prepareFiles();
                    if (!prep.startsWith("rc=0")) {
                        setStatus("Не удалось подготовить файлы:\n" + prep);
                        return;
                    }
                    String start = runSu("nohup sh '" + REMOTE_DIR + "/bypass.sh' >/dev/null 2>&1 </dev/null &");
                    if (!start.startsWith("rc=0")) {
                        setStatus("Не удалось запустить анти-рут:\n" + start);
                        return;
                    }
                    setStatus("Анти-рут запущен. Лог: " + REMOTE_DIR + "/bypass.log");
                    scheduleLogRefresh(2500);
                } catch (Exception e) {
                    setStatus("Ошибка: " + e);
                }
            }
        });
    }

    private void checkStatus() {
        setStatus("Проверка...");
        exec.execute(new Runnable() {
            @Override public void run() {
                String cmd =
                        "echo '=== ПРОВЕРКА ==='; " +
                        "echo -n 'root: '; id 2>/dev/null; " +
                        "echo -n 'Gorilla Tag PID: '; pidof " + GAME_PACKAGE + " 2>/dev/null; echo; " +
                        "echo -n 'appsafety PID: '; pidof " + SAFETY_PACKAGE + " 2>/dev/null; echo; " +
                        "echo -n 'frida-inject PID: '; pidof frida-inject 2>/dev/null; echo; " +
                        "echo '--- active injectors ---'; ps -A -o PID,ARGS 2>/dev/null | grep -E 'frida-inject|agent.js|bypass.js' | grep -v grep; " +
                        "echo '--- state ---'; " +
                        "ps -A -o PID,ARGS 2>/dev/null | grep -v grep | grep -q 'bypass.js' && echo 'bypass: RUNNING' || echo 'bypass: NOT running'; " +
                        "ps -A -o PID,ARGS 2>/dev/null | grep -v grep | grep -q 'agent.js' && echo 'LibPaste inject: RUNNING' || echo 'LibPaste inject: NOT running'; " +
                        "grep -q 'Unknown option' " + REMOTE_DIR + "/bypass.log 2>/dev/null && echo 'bypass: ERROR (bad option)'; " +
                        "grep -q 'Unknown option' " + REMOTE_DIR + "/inject.log 2>/dev/null && echo 'LibPaste: ERROR (bad option)'; " +
                        "echo '--- LibPaste log ---'; tail -n 8 " + REMOTE_DIR + "/inject.log 2>/dev/null; echo; " +
                        "echo '--- bypass log ---'; tail -n 8 " + REMOTE_DIR + "/bypass.log 2>/dev/null; echo; ";
                String out = runSu(cmd);
                if (out.length() > 8000)
                    out = out.substring(out.length() - 8000);
                setStatus(out);
            }
        });
    }

    private void showLog() {
        setStatus("Чтение лога...");
        exec.execute(new Runnable() {
            @Override public void run() {
                String log = runSu("echo '--- LibPaste ---'; cat " + REMOTE_DIR + "/inject.log 2>/dev/null; echo; echo '--- Anti-root bypass ---'; cat " + REMOTE_DIR + "/bypass.log 2>/dev/null; echo; echo '--- processes ---'; echo -n 'frida-inject: '; pidof frida-inject 2>/dev/null; echo; echo -n 'gorilla: '; pidof " + GAME_PACKAGE + " 2>/dev/null; echo; echo -n 'appsafety: '; pidof " + SAFETY_PACKAGE + " 2>/dev/null");
                if (log.length() > 8000)
                    log = log.substring(log.length() - 8000);
                setStatus("=== LOG ===\n" + log);
            }
        });
    }

    private void scheduleLogRefresh(final long delayMs) {
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                exec.execute(new Runnable() {
                    @Override public void run() {
                        String log = runSu("echo '--- LibPaste ---'; cat " + REMOTE_DIR + "/inject.log 2>/dev/null; echo; echo '--- Anti-root bypass ---'; cat " + REMOTE_DIR + "/bypass.log 2>/dev/null");
                        if (log.length() > 3000)
                            log = log.substring(log.length() - 3000);
                        String cur = runSu("echo -n 'frida-inject: '; pidof frida-inject 2>/dev/null");
                        setStatus(cur.replace("\n", " ") + "\n\n=== LOG ===\n" + log);
                    }
                });
            }
        }, delayMs);
    }

    private void writeLocalFile(File f, String content) throws IOException {
        FileWriter w = new FileWriter(f);
        try {
            w.write(content);
        } finally {
            w.close();
        }
    }

    private void copyAsset(String name, File dest) throws IOException {
        InputStream in = getAssets().open(name);
        FileOutputStream out = new FileOutputStream(dest);
        try {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0)
                out.write(buf, 0, n);
        } finally {
            try { in.close(); } catch (Exception ignored) { }
            try { out.close(); } catch (Exception ignored) { }
        }
    }

    private String prepareFiles() throws IOException {
        File agentLocal = new File(getFilesDir(), "libpaste_agent.js");
        copyAsset("libpaste_agent.js", agentLocal);
        File bypassLocal = new File(getFilesDir(), "fazzybypass.js");
        copyAsset("fazzybypass.js", bypassLocal);
        File injectorLocal = new File(getFilesDir(), "frida-inject.bin");
        copyAsset("frida-inject.bin", injectorLocal);
        if (injectorLocal.length() < 1000000)
            return "ERR: frida-inject.bin extract failed, size=" + injectorLocal.length();
        File startLocal = new File(getFilesDir(), "start.sh");
        writeLocalFile(startLocal, START_SCRIPT);
        File bypassScriptLocal = new File(getFilesDir(), "bypass.sh");
        writeLocalFile(bypassScriptLocal, BYPASS_SCRIPT);

        String cmd = "mkdir -p '" + REMOTE_DIR + "' && " +
                "cp '" + injectorLocal.getAbsolutePath() + "' '" + REMOTE_DIR + "/frida-inject.tmp' && chmod 755 '" + REMOTE_DIR + "/frida-inject.tmp' && " +
                "mv -f '" + REMOTE_DIR + "/frida-inject.tmp' '" + REMOTE_DIR + "/frida-inject' && " +
                "if [ -f '/sdcard/libpaste_agent.js' ]; then cp '/sdcard/libpaste_agent.js' '" + REMOTE_DIR + "/agent.js'; " +
                "elif [ -f '/sdcard/Download/libpaste_agent.js' ]; then cp '/sdcard/Download/libpaste_agent.js' '" + REMOTE_DIR + "/agent.js'; " +
                "else cp '" + agentLocal.getAbsolutePath() + "' '" + REMOTE_DIR + "/agent.js'; fi && chmod 644 '" + REMOTE_DIR + "/agent.js' && " +
                "cp '" + bypassLocal.getAbsolutePath() + "' '" + REMOTE_DIR + "/bypass.js' && chmod 644 '" + REMOTE_DIR + "/bypass.js' && " +
                "cp '" + startLocal.getAbsolutePath() + "' '" + REMOTE_DIR + "/start.sh' && chmod 755 '" + REMOTE_DIR + "/start.sh' && " +
                "cp '" + bypassScriptLocal.getAbsolutePath() + "' '" + REMOTE_DIR + "/bypass.sh' && chmod 755 '" + REMOTE_DIR + "/bypass.sh'";
        return runSu(cmd);
    }

    private String startRootScript(String mode) {
        String cmd = "nohup sh '" + REMOTE_DIR + "/start.sh' " + mode + " >/dev/null 2>&1 </dev/null &";
        return runSu(cmd);
    }

    private String runSu(String cmd) {
        String[] suPaths = new String[] { "su", "/system/bin/su", "/sbin/su", "/debug_ramdisk/su" };
        Exception lastError = null;
        for (int i = 0; i < suPaths.length; i++) {
            try {
                Process p = new ProcessBuilder(suPaths[i], "-c", cmd).redirectErrorStream(true).start();
                InputStream is = p.getInputStream();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0)
                    bos.write(buf, 0, n);
                int rc = p.waitFor();
                String out = bos.toString("UTF-8").trim();
                return "rc=" + rc + (out.isEmpty() ? "" : "\n" + out);
            } catch (Exception e) {
                lastError = e;
            }
        }
        return "ERR: " + lastError;
    }

    private void checkForUpdates(final boolean manual) {
        if (updateCheckRunning)
            return;
        updateCheckRunning = true;
        manualUpdateBtn.setEnabled(false);
        manualUpdateBtn.setText("Проверка обновлений...");
        updateExec.execute(new Runnable() {
            @Override public void run() {
                UpdateConfig config = UpdateConfig.load(MainActivity.this);
                final UpdateChecker.Result result =
                        UpdateChecker.check(config.repo, config.assetName, currentVersionName());
                ui.post(new Runnable() {
                    @Override public void run() { finishUpdateCheck(result, manual); }
                });
            }
        });
    }

    private void finishUpdateCheck(UpdateChecker.Result result, boolean manual) {
        updateCheckRunning = false;
        if (isFinishing() || isDestroyed())
            return;
        manualUpdateBtn.setEnabled(true);
        manualUpdateBtn.setText("Проверить обновления");
        if (result.status == UpdateChecker.Status.UPDATE) {
            showUpdateOverlay(result.info);
        } else if (manual) {
            showInfoDialog("Обновления", result.message);
        }
    }

    private String currentVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void showInfoDialog(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("ОК", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { dialog.dismiss(); }
                })
                .show();
    }

    private void showUpdateOverlay(UpdateInfo info) {
        if (updateOverlay != null)
            return;
        currentUpdate = info;
        String current = currentVersionName();
        String currentText = current == null ? "?" : current;

        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.rgb(10, 11, 18));
        overlay.setClickable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(dp(64), dp(44), dp(64), dp(24));

        TextView title = new TextView(this);
        title.setText("Доступно обновление");
        title.setTextColor(Color.rgb(255, 159, 26));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 38);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(title);

        TextView body = new TextView(this);
        body.setText("Вы можете закрыть данное окно и продолжить пользоваться клиентом, но в новом обновлении доступны новые функции или фиксы.");
        body.setTextColor(Color.rgb(225, 230, 240));
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(0, dp(14), 0, 0);
        content.addView(body);

        TextView versions = new TextView(this);
        versions.setText("Установлена версия: " + currentText + "   •   Новая версия: " + info.tag);
        versions.setTextColor(Color.rgb(255, 217, 160));
        versions.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        versions.setGravity(Gravity.CENTER_HORIZONTAL);
        versions.setPadding(0, dp(12), 0, 0);
        content.addView(versions);

        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > MAX_NOTES_CHARS)
            notes = notes.substring(0, MAX_NOTES_CHARS) + "\n…";
        if (!notes.isEmpty()) {
            TextView notesTitle = new TextView(this);
            notesTitle.setText("Что нового:");
            notesTitle.setTextColor(Color.rgb(255, 159, 26));
            notesTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            notesTitle.setTypeface(Typeface.DEFAULT_BOLD);
            notesTitle.setGravity(Gravity.CENTER_HORIZONTAL);
            notesTitle.setPadding(0, dp(14), 0, 0);
            content.addView(notesTitle);

            ScrollView notesScroll = new ScrollView(this);
            notesScroll.setPadding(0, dp(6), 0, 0);
            TextView notesView = new TextView(this);
            notesView.setText(notes);
            notesView.setTextColor(Color.rgb(208, 212, 224));
            notesView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            notesView.setGravity(Gravity.CENTER_HORIZONTAL);
            notesScroll.addView(notesView);
            LinearLayout.LayoutParams notesLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
            notesLp.topMargin = dp(6);
            content.addView(notesScroll, notesLp);
        } else {
            content.addView(new View(this), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        updateStatusView = new TextView(this);
        updateStatusView.setTextColor(Color.rgb(255, 107, 122));
        updateStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        updateStatusView.setGravity(Gravity.CENTER_HORIZONTAL);
        updateStatusView.setPadding(0, dp(8), 0, 0);
        updateStatusView.setVisibility(View.GONE);
        content.addView(updateStatusView);

        updateActionBtn = makeOverlayButton("Обновить");
        updateActionBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startUpdateDownload(); }
        });
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actionLp.topMargin = dp(14);
        content.addView(updateActionBtn, actionLp);

        overlay.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        close.setTypeface(Typeface.DEFAULT_BOLD);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Закрыть");
        close.setBackground(makeRoundedBg(Color.rgb(44, 46, 68), dp(28)));
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissUpdateOverlay(); }
        });
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.TOP | Gravity.END);
        closeLp.setMargins(0, dp(16), dp(16), 0);
        overlay.addView(close, closeLp);

        updateOverlay = overlay;
        container.addView(overlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void dismissUpdateOverlay() {
        if (updateOverlay != null) {
            container.removeView(updateOverlay);
            updateOverlay = null;
        }
        updateStatusView = null;
        updateActionBtn = null;
        currentUpdate = null;
    }

    private void startUpdateDownload() {
        UpdateInfo info = currentUpdate;
        if (info == null || downloadingUpdate)
            return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            setUpdateStatus("Разреши установку приложений из этого источника в настройках, затем нажми «Обновить» ещё раз.");
            openUnknownSourcesSettings();
            return;
        }
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) {
                setUpdateStatus("Менеджер загрузок недоступен на устройстве.");
                return;
            }
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(info.apkUrl));
            req.setTitle(info.apkName);
            req.setDescription("Обновление LibPaste");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, DOWNLOADED_APK_NAME);
            pendingDownloadId = dm.enqueue(req);
            downloadingUpdate = true;
            clearUpdateStatus();
            if (updateActionBtn != null) {
                updateActionBtn.setEnabled(false);
                updateActionBtn.setText("Загрузка обновления...");
            }
        } catch (RuntimeException e) {
            downloadingUpdate = false;
            pendingDownloadId = -1L;
            setUpdateStatus("Не удалось начать загрузку: " + e.getMessage());
        }
    }

    private void openUnknownSourcesSettings() {
        try {
            Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            perm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(perm);
        } catch (RuntimeException e) {
            try {
                Intent fallback = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
            } catch (RuntimeException ignored) {
                setUpdateStatus("Не удалось открыть настройки разрешения установки. Разреши установку неизвестных приложений вручную и нажми «Обновить» ещё раз.");
            }
        }
    }

    private final BroadcastReceiver downloadReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction()))
                return;
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (id < 0 || id != pendingDownloadId)
                return;
            pendingDownloadId = -1L;
            downloadingUpdate = false;
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (dm == null) {
                handleDownloadFailed(null);
                return;
            }
            Cursor c = dm.query(new DownloadManager.Query().setFilterById(id));
            if (c == null) {
                handleDownloadFailed(null);
                return;
            }
            int status = -1;
            int reason = -1;
            try {
                if (c.moveToFirst()) {
                    status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                }
            } finally {
                c.close();
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                handleDownloadFailed("код " + reason);
                return;
            }
            if (updateActionBtn != null) {
                updateActionBtn.setEnabled(true);
                updateActionBtn.setText("Обновить");
            }
            Uri apkUri = dm.getUriForDownloadedFile(id);
            if (apkUri == null) {
                handleDownloadFailed(null);
                return;
            }
            // Окно уже закрыто — не выдёргиваем установщик поверх игры, файл остаётся в уведомлении загрузок.
            if (updateOverlay == null)
                return;
            clearUpdateStatus();
            try {
                Intent install = new Intent(Intent.ACTION_VIEW);
                install.setDataAndType(apkUri, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(install);
            } catch (RuntimeException e) {
                setUpdateStatus("Не удалось открыть установщик: " + e.getMessage() + ". Файл скачан — установи его из уведомления о загрузке.");
            }
        }
    };

    private void handleDownloadFailed(String detail) {
        if (updateOverlay == null)
            return;
        if (updateActionBtn != null) {
            updateActionBtn.setEnabled(true);
            updateActionBtn.setText("Обновить");
        }
        String suffix = detail == null || detail.isEmpty() ? "." : " (" + detail + ").";
        setUpdateStatus("Не удалось скачать обновление" + suffix + " Попробуй ещё раз.");
    }

    private void setUpdateStatus(String text) {
        if (updateStatusView == null)
            return;
        updateStatusView.setText(text);
        updateStatusView.setVisibility(View.VISIBLE);
    }

    private void clearUpdateStatus() {
        if (updateStatusView == null)
            return;
        updateStatusView.setText("");
        updateStatusView.setVisibility(View.GONE);
    }

    private Button makeOverlayButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        b.setTextColor(Color.rgb(10, 11, 18));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeRoundedBg(Color.rgb(255, 159, 26), dp(14)));
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        return b;
    }

    private GradientDrawable makeRoundedBg(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    @Override
    public void onBackPressed() {
        if (updateOverlay != null) {
            dismissUpdateOverlay();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (receiverRegistered) {
            unregisterReceiver(downloadReceiver);
            receiverRegistered = false;
        }
        updateExec.shutdownNow();
        exec.shutdownNow();
    }
}
