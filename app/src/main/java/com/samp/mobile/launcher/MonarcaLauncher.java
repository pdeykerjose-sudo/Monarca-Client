
package com.samp.mobile.launcher;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import android.view.Gravity;
import java.io.File;

public class MonarcaLauncher extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(32, 32, 32, 32);
        layout.setBackgroundColor(Color.rgb(18, 12, 28));

        TextView title = new TextView(this);
        title.setText("MONARCA ROLEPLAY");
        title.setTextSize(28);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);

        TextView status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 30, 0, 30);
        status.setText("Launcher de diagnostico");
        layout.addView(status);

        Button check = new Button(this);
        check.setText("VERIFICAR RECURSOS");

        check.setOnClickListener(v -> {
            File root = getExternalFilesDir(null);

            if (root == null) {
                status.setText("Almacenamiento no disponible");
                return;
            }

            File config = new File(root, "SAMP/settings.ini");
            status.setText("Configuracion: " +
                (config.exists() ? "Encontrada" : "Faltante") +
                "\nCarpeta: " + root.getAbsolutePath());
        });

        layout.addView(check);

        Button play = new Button(this);
        play.setText("PROBAR MOTOR");

        play.setOnClickListener(v -> {
            Intent intent = new Intent();
            intent.setClassName(this,
                "com.samp.mobile.game.SAMP");
            startActivity(intent);
        });

        layout.addView(play);

        setContentView(layout);
    }
}
