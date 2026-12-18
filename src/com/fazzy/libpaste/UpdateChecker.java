package com.fazzy.libpaste;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Проверка последнего GitHub Release в публичном репозитории. */
final class UpdateChecker {
    enum Status { UPDATE, UP_TO_DATE, ERROR }

    static final class Result {
        final Status status;
        final UpdateInfo info;
        final String message;

        private Result(Status status, UpdateInfo info, String message) {
            this.status = status;
            this.info = info;
            this.message = message;
        }

        static Result update(UpdateInfo info) {
            return new Result(Status.UPDATE, info, "");
        }

        static Result upToDate(String message) {
            return new Result(Status.UP_TO_DATE, null, message);
        }

        static Result error(String message) {
            return new Result(Status.ERROR, null, message);
        }
    }

    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final String USER_AGENT = "LibPasteLoader";

    private UpdateChecker() {
    }

    static Result check(String repo, String assetName, String currentVersion) {
        if (!UpdateConfig.isRepoValid(repo)) {
            return Result.error("Репозиторий обновлений не настроен.\nУкажи owner/repo в loader\\update_config.properties и пересобери APK (build_loader.bat).");
        }
        if (Version.parse(currentVersion) == null) {
            return Result.error("Не удалось определить установленную версию приложения.");
        }
        return checkUrl("https://api.github.com/repos/" + repo + "/releases/latest", assetName, currentVersion);
    }

    /** Отдельный вход для тестов: в продакшене URL всегда указывает на api.github.com. */
    static Result checkUrl(String apiUrl, String assetName, String currentVersion) {
        String body;
        try {
            body = httpGet(apiUrl);
        } catch (IOException e) {
            return Result.error("Не удалось проверить обновления: " + describe(e));
        }

        JSONObject json;
        try {
            json = new JSONObject(body);
        } catch (JSONException e) {
            return Result.error("GitHub вернул неожиданный ответ.");
        }

        String tag = optString(json, "tag_name");
        if (tag.isEmpty())
            return Result.error("В последнем релизе нет тега версии.");
        if (Version.parse(tag) == null)
            return Result.error("Не удалось разобрать версию релиза: " + tag);
        if (!Version.isNewer(tag, currentVersion))
            return Result.upToDate("Установлена последняя версия: " + currentVersion + " (последний релиз: " + tag + ").");

        String apkUrl = null;
        String apkName = null;
        JSONArray assets = json.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null)
                    continue;
                String name = optString(a, "name");
                String url = optString(a, "browser_download_url");
                if (!name.toLowerCase(Locale.ROOT).endsWith(".apk") || !url.startsWith("https://"))
                    continue;
                if (apkUrl == null) {
                    apkUrl = url;
                    apkName = name;
                }
                if (assetName != null && !assetName.isEmpty() && name.equalsIgnoreCase(assetName)) {
                    apkUrl = url;
                    apkName = name;
                    break;
                }
            }
        }
        if (apkUrl == null)
            return Result.error("В релизе " + tag + " нет APK-файла на HTTPS.");

        return Result.update(new UpdateInfo(tag, optString(json, "body"), apkName, apkUrl));
    }

    private static String httpGet(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            int code = conn.getResponseCode();
            if (code != 200) {
                if (code == 404)
                    throw new IOException("репозиторий или релиз не найден (HTTP 404)");
                if (code == 403)
                    throw new IOException("доступ запрещён или исчерпан лимит запросов GitHub (HTTP 403)");
                throw new IOException("HTTP " + code);
            }
            InputStream in = conn.getInputStream();
            try {
                return readUtf8Capped(in);
            } finally {
                in.close();
            }
        } finally {
            if (conn != null)
                conn.disconnect();
        }
    }

    private static String readUtf8Capped(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_BODY_BYTES)
                throw new IOException("ответ GitHub слишком большой");
            bos.write(buf, 0, n);
        }
        return bos.toString("UTF-8");
    }

    private static String optString(JSONObject o, String key) {
        if (o.isNull(key))
            return "";
        String v = o.optString(key, "");
        return v == null ? "" : v;
    }

    private static String describe(IOException e) {
        String msg = e.getMessage();
        return msg == null || msg.isEmpty() ? e.getClass().getSimpleName() : msg;
    }
}
