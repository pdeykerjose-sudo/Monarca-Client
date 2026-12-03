package com.samp.mobile.game;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Toast;

import com.bytedance.shadowhook.ShadowHook;
import com.joom.paranoid.Obfuscate;
import com.samp.mobile.launcher.util.SharedPreferenceCore;
import com.samp.mobile.launcher.util.SignatureChecker;
import com.wardrumstudios.utils.WarMedia;

@Obfuscate
public class GTASA extends WarMedia {
    // public static GTASA gtasaSelf = null;
    static String vmVersion;
    private boolean once = false;

    public static class DiagnosticApp extends android.app.Application {
        private static java.io.File report;
        @Override public void onCreate() {
            super.onCreate();
            report = new java.io.File(getFilesDir(), "motor-diagnostico.txt");
        }
        public static void mark(String stage) {
            Log.i("MonarcaMotor", stage);
            if (report == null) return;
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(report)) {
                out.write(stage.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.getFD().sync();
            } catch (java.io.IOException e) { Log.e("MonarcaMotor", "Registro", e); }
        }
    }

    static {
        DiagnosticApp.mark("01: ShadowHook");
        ShadowHook.init(new ShadowHook.ConfigBuilder()
                .setMode(ShadowHook.Mode.UNIQUE)
                .build());

        DiagnosticApp.mark("02: ShadowHook terminado");
        vmVersion = null;
        System.out.println("**** Loading SO's");
        try {
            vmVersion = System.getProperty("java.vm.version");
            System.out.println("vmVersion " + vmVersion);
            System.loadLibrary("ImmEmulatorJ");
        }
        catch (ExceptionInInitializerError | UnsatisfiedLinkError ignored) {
        }
        DiagnosticApp.mark("03: Cargando GTASA");
        System.loadLibrary("GTASA");
        DiagnosticApp.mark("04: Cargando bass");
        System.loadLibrary("bass");
        DiagnosticApp.mark("05: Cargando samp");
        System.loadLibrary("samp");
        DiagnosticApp.mark("06: Bibliotecas cargadas");
    }

    public static void staticEnterSocialClub()
    {
        //  gtasaSelf.EnterSocialClub();
    }

    public static void staticExitSocialClub() {
        //gtasaSelf.ExitSocialClub();
    }

    public void AfterDownloadFunction() {

    }

    public void EnterSocialClub() {

    }

    public void ExitSocialClub() {

    }

    public boolean ServiceAppCommand(String str, String str2)
    {
        return false;
    }

    public int ServiceAppCommandValue(String str, String str2)
    {
        return 0;
    }

    public native void main();

    public void onActivityResult(int i, int i2, Intent intent)
    {
        super.onActivityResult(i, i2, intent);
    }

    public void onConfigurationChanged(Configuration configuration)
    {
        super.onConfigurationChanged(configuration);
    }

    public void onCreate(Bundle bundle)
    {
        if(!once)
        {
            once = true;
        }

        //if(!SignatureChecker.isSignatureValid(this, getPackageName()))
        //{
        //Toast.makeText(this, "Use original launcher! No remake", Toast.LENGTH_LONG).show();
        //return;
        //}

        System.out.println("GTASA onCreate");
        //  gtasaSelf = this;
        //  wantsAccelerometer = true;

        DiagnosticApp.mark("07: WarMedia onCreate");
        super.onCreate(bundle);
        DiagnosticApp.mark("08: WarMedia terminado");

        if (new SharedPreferenceCore().getBoolean(this, "MLOADER")) {
            try {
                DiagnosticApp.mark("09: Cargando monetloader");
                System.loadLibrary("monetloader");
            } catch (ExceptionInInitializerError | UnsatisfiedLinkError e) {
                Log.e("AXL", e.getMessage());
            }
        }
    }

    public void onDestroy()
    {
        System.out.println("GTASA onDestroy");
        super.onDestroy();
    }

    public boolean onKeyDown(int i, KeyEvent keyEvent)
    {
        return super.onKeyDown(i, keyEvent);
    }

    public void onPause()
    {
        System.out.println("GTASA onPause");
        super.onPause();
    }

    public void onRestart()
    {
        System.out.println("GTASA onRestart");
        super.onRestart();
    }

    public void onResume()
    {
        DiagnosticApp.mark("10: onResume");
        System.out.println("GTASA onResume");
        super.onResume();
        DiagnosticApp.mark("11: onResume terminado");
    }

    public void onStart()
    {
        System.out.println("GTASA onStart");
        super.onStart();
    }

    public void onStop()
    {
        System.out.println("GTASA onStop");
        super.onStop();
    }

    public native void setCurrentScreenSize(int i, int i2);
}
