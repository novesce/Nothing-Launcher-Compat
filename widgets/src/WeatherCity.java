// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.os.Bundle;
import android.text.Html;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WeatherCity extends Activity {
    private EditText query;
    private TextView info;
    private Button search;
    private static final String HELP =
            "Open-Meteo receives your search and the selected city’s coordinates "
            + "for hourly forecasts. No device location is used.";

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        box.setMinimumWidth(14 * pad);
        TextView title = new TextView(this);
        String selected = Forecast.city(this);
        title.setText(selected.isEmpty() ? "Choose a city" : "Weather  ·  " + selected);
        title.setTextSize(20);
        title.setTextColor(0xffffffff);
        box.addView(title);
        query = new EditText(this);
        query.setHint("City name");
        query.setSingleLine();
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, a, k) -> {
            if (a != EditorInfo.IME_ACTION_SEARCH)
                return false;
            find();
            return true;
        });
        box.addView(query);
        info = new TextView(this);
        info.setText(HELP);
        box.addView(info);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        Button refresh = new Button(this);
        refresh.setText("Refresh");
        refresh.setOnClickListener(v -> {
            Forecast.prefs(this).edit().putBoolean("force", true).apply();
            Forecast.reload(this);
            finish();
        });
        search = new Button(this);
        search.setText("Search");
        search.setOnClickListener(v -> find());
        if (!selected.isEmpty())
            row.addView(refresh);
        row.addView(search);
        box.addView(row);
        if (!selected.isEmpty()) {
            Button clear = new Button(this);
            clear.setText("Clear city and forecast");
            clear.setOnClickListener(v -> {
                Forecast.clearCity(this);
                finish();
            });
            box.addView(clear);
        }
        TextView credit = new TextView(this);
        credit.setText(Html.fromHtml("Weather by <a href='https://open-meteo.com/'>Open-Meteo</a> · "
                        + "<a href='https://creativecommons.org/licenses/by/4.0/'>CC BY 4.0</a><br>"
                        + "Locations by <a href='https://www.geonames.org/'>GeoNames</a>",
                Html.FROM_HTML_MODE_COMPACT));
        credit.setMovementMethod(LinkMovementMethod.getInstance());
        credit.setPadding(0, pad / 2, 0, 0);
        box.addView(credit);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        if (ColorSettings.dark(this))
            box.setBackgroundColor(getColor(R.color.intelligence_panel_background_color));
        setContentView(scroll);
    }

    private void find() {
        if (!search.isEnabled())
            return;
        String text = query.getText().toString().trim();
        if (text.length() < 2 || text.length() > 100) {
            query.setError("Enter 2 to 100 characters");
            return;
        }
        search.setEnabled(false);
        query.setEnabled(false);
        info.setText("Searching…");
        Forecast.IO.execute(() -> {
            try {
                JSONArray data = Forecast.request("https://geocoding-api.open-meteo.com/v1/search?name="
                                                 + Uri.encode(text) + "&count=6&language=en&format=json")
                                         .optJSONArray("results");
                int n = data == null ? 0 : Math.min(6, data.length());
                String[] labels = new String[n], names = new String[n], xy = new String[n];
                for (int i = 0; i < n; i++) {
                    JSONObject item = data.getJSONObject(i);
                    names[i] = item.getString("name");
                    String area = item.optString("admin1", "");
                    labels[i] = names[i] + (area.isEmpty() || area.equals(names[i]) ? "" : ", " + area)
                            + ", " + item.optString("country", "");
                    xy[i] = item.getDouble("latitude") + "," + item.getDouble("longitude");
                }
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed())
                        return;
                    ready(n == 0 ? "No matches. Try a different spelling." : HELP);
                    if (n > 0)
                        new AlertDialog.Builder(this)
                                .setTitle("Choose city")
                                .setItems(labels,
                                        (dialog, i) -> {
                                            Forecast.change(this, names[i], xy[i]);
                                            finish();
                                        })
                                .setNegativeButton(android.R.string.cancel, null)
                                .show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> ready("Couldn’t reach city search. Try again."));
            }
        });
    }

    private void ready(String message) {
        if (isFinishing() || isDestroyed())
            return;
        search.setEnabled(true);
        query.setEnabled(true);
        info.setText(message);
    }
}
