package com.fazzy.libpaste;

final class UpdateInfo {
    final String tag;
    final String notes;
    final String apkName;
    final String apkUrl;

    UpdateInfo(String tag, String notes, String apkName, String apkUrl) {
        this.tag = tag;
        this.notes = notes;
        this.apkName = apkName;
        this.apkUrl = apkUrl;
    }
}
