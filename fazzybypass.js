// frida -H 127.0.0.1:27042 -n com.oculus.appsafety -l fazzybypass.js

var done = false;

function hook() {
    if (done) return;

    Java.perform(function () {
        var sig = Java.use("com.oculus.appsafety.signals.SuperUserSafetySignal");
        var AL  = Java.use("java.util.ArrayList");

        sig.checkPackages.implementation = function () { return AL.$new(); };
        sig.checkBinaries.implementation = function () { return AL.$new(); };

        done = true;
        console.log("Fazzy: ok");
    });
}

function go() {
    try { if (Java && Java.available) hook(); } catch (e) {}
    return done;
}

if (!go()) {
    var n = 0;
    var t = setInterval(function () {
        if (go() || ++n > 200) clearInterval(t);
    }, 250);
}
