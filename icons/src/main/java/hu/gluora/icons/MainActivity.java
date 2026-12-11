package hu.gluora.icons;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Shows the icons and how to turn them on. The icons themselves are picked up by the launcher. */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad * 2, pad, pad);
        col.setBackgroundColor(Color.rgb(0x12, 0x15, 0x1B));

        TextView title = new TextView(this);
        title.setText("Gluora ikonok");
        title.setTextColor(Color.rgb(0x5E, 0xC4, 0xA0));
        title.setTextSize(26);
        col.addView(title);

        TextView info = new TextView(this);
        info.setText("Bekapcsolás: Lawnchair beállítások → Általános → Ikoncsomag → Gluora ikonok.\n\n"
                + "Ha egy appnak nincs saját ikonja, a launcherben az app ikonját hosszan nyomva → Szerkesztés "
                + "→ ikon koppintás → Gluora ikonok, és ott kézzel kiválaszthatod.");
        info.setTextColor(Color.rgb(0xEC, 0xEE, 0xF2));
        info.setTextSize(15);
        info.setPadding(0, pad, 0, pad);
        col.addView(info);

        ImageView preview = new ImageView(this);
        preview.setImageResource(R.drawable.zz_preview);
        preview.setAdjustViewBounds(true);
        col.addView(preview);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
    }
}
