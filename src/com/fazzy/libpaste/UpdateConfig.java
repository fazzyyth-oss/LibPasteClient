package com.fazzy.libpaste;

import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Настройки апдейтера, читаются из assets/update_config.properties. */
final class UpdateConfig {
    private static final String ASSET = "update_config.properties";
    private static final String PLACEHOLDER = "OWNER/REPO";

    final String repo;
    final String assetName;

    private UpdateConfig(String repo, String assetName) {
        this.repo = repo;
        this.assetName = assetName;
    }

    static UpdateConfig load(Context context) {
        Properties p = new Properties();
        try (InputStream in = context.getAssets().open(ASSET)) {
            p.load(in);
        } catch (IOException e) {
            return new UpdateConfig("", "");
        }
        return new UpdateConfig(p.getProperty("repo", "").trim(), p.getProperty("asset", "").trim());
    }

    static boolean isRepoValid(String repo) {
        if (repo == null || repo.length() > 140 || repo.equalsIgnoreCase(PLACEHOLDER))
            return false;
        int slash = repo.indexOf('/');
        if (slash <= 0 || slash != repo.lastIndexOf('/') || slash == repo.length() - 1)
            return false;
        for (int i = 0; i < repo.length(); i++) {
            char c = repo.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.' || c == '/';
            if (!ok)
                return false;
        }
        return true;
    }
}
