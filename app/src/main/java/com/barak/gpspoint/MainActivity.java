package com.barak.gpspoint;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The whole app is one screen, read top to bottom: what is happening now, then
 * the three things you do, then the small print.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_NOTIFICATIONS = 20;
    private static final int SEARCH_TIMEOUT_MS = 15000;
    private static final int MAX_RESULTS = 5;

    // Views the screen keeps a handle on, because their state changes.
    LinearLayout root, results, statusCard, coordinatePanel;
    TextView state, active, activeCoordinates, chosen, chosenCoordinates, feedback;
    TextView search, start, stop;
    ImageView statusIcon, disclosureChevron;
    EditText query, latitude, longitude;
    Point selected;

    private Design d;
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService worker = Executors.newCachedThreadPool();
    int searchGeneration = 0;

    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        d = new Design(this);
        // A killed process cannot run service cleanup. Remove our stale test providers on reopen.
        if (!MockService.running) {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            for (String provider : new String[]{
                    LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                try {
                    lm.removeTestProvider(provider);
                } catch (RuntimeException ignored) {
                    // Nothing of ours was registered. Nothing to undo.
                }
            }
        }
        build();
        loadSelection();
    }

    // --- building the screen -------------------------------------------------

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(d.background);
        scroll.setClipToPadding(false);

        root = d.column();
        root.setPadding(d.dp(Design.XL), d.dp(Design.XL), d.dp(Design.XL), d.dp(Design.XXL));
        scroll.addView(root);
        setContentView(scroll);

        dressSystemBars();
        // Keep every control clear of the notch and the gesture bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            root.setPadding(
                    d.dp(Design.XL) + insets.getSystemWindowInsetLeft(),
                    d.dp(Design.XL) + insets.getSystemWindowInsetTop(),
                    d.dp(Design.XL) + insets.getSystemWindowInsetRight(),
                    d.dp(Design.XXL) + insets.getSystemWindowInsetBottom());
            return insets;
        });

        addHeader();
        addStatusCard();
        addSearchStep();
        addDestinationStep();
        addSetupStep();
        addSmallPrint();
    }

    /**
     * From Android 16, an app targeting API 36 is always drawn edge to edge and
     * the status and navigation bar colours are ignored, so the page background
     * shows through. All that is left to set is whether the bar icons are drawn
     * dark, which they must be over our light theme.
     */
    private void dressSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) {
                int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                bars.setSystemBarsAppearance(d.dark ? 0 : lightBars, lightBars);
            }
            return;
        }
        getWindow().setStatusBarColor(d.background);
        getWindow().setNavigationBarColor(d.background);
        if (!d.dark) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    private void addHeader() {
        LinearLayout brand = d.row();
        brand.addView(d.icon(R.drawable.ic_pin, d.primary, 20));
        TextView name = d.overline("Free Fake GPS");
        name.setTextColor(d.primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = d.dp(Design.SM);
        brand.addView(name, lp);
        root.addView(brand);

        root.addView(d.display("Choose your\nlocation"), d.fill(Design.MD));
        root.addView(d.body("Find a place, pick the right one, then set it as your "
                + "phone's location."), d.fill(Design.SM));
    }

    /**
     * The first thing on screen answers the only question that matters at a
     * glance: is my real location being replaced right now?
     */
    private void addStatusCard() {
        statusCard = d.card();
        LinearLayout header = d.row();
        statusIcon = d.icon(R.drawable.ic_idle, d.muted, 22);
        header.addView(statusIcon);

        LinearLayout lines = d.column();
        state = d.title("Stopped");
        active = d.caption("Your real location is not being replaced.");
        lines.addView(state);
        lines.addView(active, d.fill(Design.XS));
        LinearLayout.LayoutParams linesParams = Design.grow();
        linesParams.leftMargin = d.dp(Design.MD);
        header.addView(lines, linesParams);
        statusCard.addView(header);

        activeCoordinates = d.mono("", Design.CAPTION, d.muted);
        activeCoordinates.setVisibility(View.GONE);
        statusCard.addView(activeCoordinates, d.fill(Design.SM));

        stop = d.dangerButton("Stop mock location", () -> {
            stopService(new Intent(this, MockService.class));
            MockService.prefs(this).edit().putString("error", "").apply();
            ui.postDelayed(this::refreshStatus, 150);
        });
        stop.setVisibility(View.GONE);
        statusCard.addView(stop, d.fill(Design.LG));

        root.addView(statusCard, d.fill(Design.XL));
    }

    private void addSearchStep() {
        LinearLayout card = d.card();
        card.addView(d.overline("Step 1 · Find a place"));
        card.addView(d.section("Where should your phone be?"), d.fill(Design.SM));

        TextView label = d.caption("Place or address");
        label.setTextColor(d.ink);
        card.addView(label, d.fill(Design.LG));

        query = d.input("Dizengoff Square, Tel Aviv", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                search();
                return true;
            }
            return false;
        });
        card.addView(query, d.fill(Design.SM));

        card.addView(d.caption("Any language your phone's geocoder understands."),
                d.fill(Design.SM));

        search = d.tonalButton("Search places", this::search);
        card.addView(search, d.fill(Design.MD));

        results = d.column();
        card.addView(results, d.fill(0));

        feedback = d.caption("Searching needs internet. Nothing is sent to us; "
                + "your phone does the lookup.");
        card.addView(feedback, d.fill(Design.MD));

        addCoordinateDisclosure(card);
        root.addView(card, d.fill(Design.LG));
    }

    /**
     * Coordinates are the offline fallback, not a second way to search, so they
     * stay folded away until someone goes looking for them.
     */
    private void addCoordinateDisclosure(LinearLayout card) {
        LinearLayout row = d.row();
        row.setMinimumHeight(d.dp(Design.TOUCH));
        row.setPadding(d.dp(Design.MD), d.dp(Design.SM), d.dp(Design.MD), d.dp(Design.SM));
        row.setBackground(d.pressable(d.shape(Color.TRANSPARENT, d.border, 14), d.ink));
        row.setClickable(true);
        row.setFocusable(true);
        row.addView(d.icon(R.drawable.ic_target, d.muted, 20));

        TextView label = d.body("Enter coordinates instead");
        label.setTextColor(d.ink);
        LinearLayout.LayoutParams labelParams = Design.grow();
        labelParams.leftMargin = d.dp(Design.MD);
        row.addView(label, labelParams);

        disclosureChevron = d.icon(R.drawable.ic_expand, d.faint, 20);
        row.addView(disclosureChevron);
        card.addView(row, d.fill(Design.LG));

        coordinatePanel = d.column();
        coordinatePanel.setVisibility(View.GONE);
        coordinatePanel.addView(d.caption(
                "Decimal degrees, with a dot as the decimal separator."), d.fill(Design.MD));
        latitude = d.input("Latitude, -90 to 90", coordinateInputType());
        longitude = d.input("Longitude, -180 to 180", coordinateInputType());
        coordinatePanel.addView(latitude, d.fill(Design.SM));
        coordinatePanel.addView(longitude, d.fill(Design.SM));
        coordinatePanel.addView(d.tonalButton("Use these coordinates", this::useCoordinates),
                d.fill(Design.MD));
        card.addView(coordinatePanel, d.fill(0));

        row.setOnClickListener(v -> toggleCoordinates());
    }

    private static int coordinateInputType() {
        return InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED;
    }

    private void toggleCoordinates() {
        boolean opening = coordinatePanel.getVisibility() == View.GONE;
        coordinatePanel.setVisibility(opening ? View.VISIBLE : View.GONE);
        float turn = opening ? 180f : 0f;
        if (d.motionAllowed()) {
            disclosureChevron.animate().rotation(turn).setDuration(180).start();
        } else {
            disclosureChevron.setRotation(turn);
        }
    }

    private void useCoordinates() {
        try {
            select(Point.parse(latitude.getText().toString(), longitude.getText().toString()));
        } catch (RuntimeException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Those coordinates are not valid")
                    .setMessage("Latitude goes from -90 to 90 and longitude from -180 to 180. "
                            + "Use a dot for decimals, like 32.0853 and 34.7818.")
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void addDestinationStep() {
        LinearLayout card = d.card();
        card.addView(d.overline("Step 2 · Selected destination"));

        LinearLayout box = d.column();
        box.setBackground(d.shape(d.surfaceSunken, d.border, 14));
        box.setPadding(d.dp(Design.LG), d.dp(Design.LG), d.dp(Design.LG), d.dp(Design.LG));
        chosen = d.body("Nothing selected yet");
        chosenCoordinates = d.mono("", Design.CAPTION, d.muted);
        chosenCoordinates.setVisibility(View.GONE);
        box.addView(chosen);
        box.addView(chosenCoordinates, d.fill(Design.XS));
        card.addView(box, d.fill(Design.MD));

        card.addView(d.caption("Check the address and the coordinates before you start."),
                d.fill(Design.MD));

        start = d.primaryButton("Set mock location", this::startMock);
        d.setEnabled(start, false);
        card.addView(start, d.fill(Design.MD));
        root.addView(card, d.fill(Design.LG));
    }

    private void addSetupStep() {
        LinearLayout card = d.card();
        card.addView(d.overline("One-time Android setup"));
        card.addView(d.body("Turn on Developer options, open Select mock location app and "
                + "choose Free Fake GPS. Keep Android Location switched on."), d.fill(Design.SM));
        card.addView(d.outlineButton("Open Developer options",
                () -> openSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)),
                d.fill(Design.LG));
        card.addView(d.outlineButton("Open Location settings",
                () -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)),
                d.fill(Design.SM));
        root.addView(card, d.fill(Design.LG));
    }

    private void addSmallPrint() {
        root.addView(d.overline("How it works"), d.fill(Design.XL));
        root.addView(d.caption("The point you choose stays fixed until you set another one or "
                + "stop. A notification stays visible while it runs, and that uses battery. "
                + "If Android stops the app, open it and start again. Stopping restores the "
                + "normal providers, though another app may hold a cached position briefly."),
                d.fill(Design.SM));
        root.addView(d.caption("This uses the official Android mock location providers. Some "
                + "apps ignore or reject them. There is no root, no hidden mode and no "
                + "detection bypass. Place searches are handled by your phone's geocoding "
                + "provider. No ads, no analytics."), d.fill(Design.MD));

        TextView version = d.caption("Free Fake GPS 1.0.0  ·  Android 8+  ·  by CMeIn");
        version.setTextColor(d.faint);
        version.setGravity(Gravity.CENTER);
        root.addView(version, d.fill(Design.XL));
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    // --- searching -----------------------------------------------------------

    void search() {
        String q = query.getText().toString().trim();
        if (q.isEmpty()) {
            query.setError("Enter a place or an address");
            query.requestFocus();
            return;
        }
        int token = ++searchGeneration;
        d.setEnabled(search, false);
        search.setText("Searching…");
        results.removeAllViews();
        feedback.setText("Looking up “" + q + "” on your phone's geocoder.");
        feedback.setTextColor(d.muted);

        Runnable timeout = () -> {
            if (token == searchGeneration) {
                searchGeneration++;
                endSearch();
                showProblem("That search took too long. Try again, or open "
                        + "“Enter coordinates instead” below.");
            }
        };
        ui.postDelayed(timeout, SEARCH_TIMEOUT_MS);

        worker.execute(() -> {
            List<Point> points = new ArrayList<>();
            String error = null;
            try {
                if (!Geocoder.isPresent()) {
                    throw new IllegalStateException("This phone has no geocoding service. "
                            + "Use “Enter coordinates instead” below.");
                }
                List<Address> found = new Geocoder(this, Locale.getDefault())
                        .getFromLocationName(q, MAX_RESULTS);
                if (found != null) {
                    for (Address a : found) {
                        if (a.hasLatitude() && a.hasLongitude()) {
                            String label = a.getMaxAddressLineIndex() >= 0
                                    ? a.getAddressLine(0) : q;
                            points.add(new Point(a.getLatitude(), a.getLongitude(), label));
                        }
                    }
                }
            } catch (Exception e) {
                error = e instanceof IllegalStateException ? e.getMessage()
                        : "Search is unavailable. Check your internet, try again, or enter "
                        + "coordinates below.";
            }
            final String message = error;
            ui.post(() -> {
                if (token != searchGeneration || isDestroyed()) {
                    return;
                }
                ui.removeCallbacks(timeout);
                endSearch();
                showResults(points, message);
            });
        });
    }

    private void endSearch() {
        d.setEnabled(search, true);
        search.setText("Search places");
    }

    void showResults(List<Point> points, String error) {
        results.removeAllViews();
        if (error != null) {
            showProblem(error);
            return;
        }
        if (points.isEmpty()) {
            showProblem("No match for that. Add a city or a country, or enter coordinates "
                    + "below.");
            return;
        }
        feedback.setTextColor(d.muted);
        feedback.setText(points.size() == 1
                ? "One match. Tap it to select it. This does not start anything yet."
                : points.size() + " matches. Tap the right one. This does not start "
                + "anything yet.");
        for (Point p : points) {
            results.addView(resultRow(p), d.fill(Design.SM));
        }
    }

    /** One place we found: name, coordinates, and a hint that it is tappable. */
    private View resultRow(Point p) {
        LinearLayout row = d.row();
        row.setMinimumHeight(d.dp(64));
        row.setPadding(d.dp(Design.MD), d.dp(Design.MD), d.dp(Design.MD), d.dp(Design.MD));
        row.setBackground(d.pressable(d.shape(d.surfaceSunken, d.border, 14), d.primary));
        row.setClickable(true);
        row.setFocusable(true);
        row.addView(d.icon(R.drawable.ic_pin, d.primary, 18));

        LinearLayout lines = d.column();
        TextView label = d.body(p.label);
        label.setTextColor(d.ink);
        lines.addView(label);
        lines.addView(d.mono(p.coordinates(), Design.CAPTION - 1, d.muted), d.fill(Design.XS));
        LinearLayout.LayoutParams linesParams = Design.grow();
        linesParams.leftMargin = d.dp(Design.MD);
        row.addView(lines, linesParams);

        row.addView(d.icon(R.drawable.ic_chevron, d.faint, 18));
        row.setContentDescription("Select " + p.label + ", " + p.coordinates());
        row.setOnClickListener(v -> select(p));
        return row;
    }

    /** Problems are stated with their fix, in the danger colour and with an icon. */
    private void showProblem(String message) {
        feedback.setTextColor(d.danger);
        feedback.setText(message);
    }

    // --- choosing and starting -----------------------------------------------

    void select(Point p) {
        results.removeAllViews();
        feedback.setTextColor(d.muted);
        feedback.setText("Selected. Set it as your mock location in step 2.");
        selected = p;
        chosen.setText(p.label);
        chosen.setTextColor(d.ink);
        chosenCoordinates.setText(p.coordinates());
        chosenCoordinates.setVisibility(View.VISIBLE);
        MockService.prefs(this).edit()
                .putBoolean("selected", true)
                .putString("lat", Double.toString(p.lat))
                .putString("lon", Double.toString(p.lon))
                .putString("label", p.label)
                .apply();
        d.setEnabled(start, true);
    }

    void loadSelection() {
        SharedPreferences p = MockService.prefs(this);
        if (p.getBoolean("selected", false)) {
            try {
                select(new Point(Double.parseDouble(p.getString("lat", "")),
                        Double.parseDouble(p.getString("lon", "")),
                        p.getString("label", "Saved location")));
                feedback.setText("Your last destination is still selected.");
            } catch (RuntimeException ignored) {
                // A half written selection is not worth recovering. Start clean.
            }
        }
        refreshStatus();
    }

    void startMock() {
        if (selected == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
            return;
        }
        launchMock();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request != REQUEST_NOTIFICATIONS) {
            return;
        }
        if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            launchMock();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Notifications are off")
                .setMessage("Android may then show this only under Active apps instead of in "
                        + "the notification drawer. You can always stop it from this screen.")
                .setPositiveButton("Start anyway", (dialog, which) -> launchMock())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchMock() {
        if (selected == null) {
            return;
        }
        try {
            startForegroundService(new Intent(this, MockService.class)
                    .putExtra("lat", selected.lat)
                    .putExtra("lon", selected.lon)
                    .putExtra("label", selected.label));
            ui.postDelayed(this::refreshStatus, 250);
        } catch (RuntimeException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Android would not start it")
                    .setMessage("Keep this screen open and try again.")
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    void refreshStatus() {
        boolean live = MockService.running;
        SharedPreferences p = MockService.prefs(this);
        String error = p.getString("error", "");
        boolean failed = !live && !error.isEmpty();

        state.setText(live ? "Mock location active" : failed ? "Could not start" : "Stopped");
        state.setTextColor(live ? d.live : failed ? d.danger : d.ink);
        statusIcon.setImageResource(live ? R.drawable.ic_live
                : failed ? R.drawable.ic_alert : R.drawable.ic_idle);
        statusIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                live ? d.live : failed ? d.danger : d.muted));
        statusCard.setBackground(d.shape(
                live ? d.liveWash : failed ? d.dangerWash : d.surface,
                live ? d.live : failed ? d.danger : d.border, 18));

        active.setText(live ? p.getString("activeLabel", "")
                : failed ? error : "Your real location is not being replaced.");
        active.setTextColor(failed ? d.danger : d.muted);
        activeCoordinates.setText(live ? p.getString("activeCoords", "") : "");
        activeCoordinates.setVisibility(live ? View.VISIBLE : View.GONE);

        stop.setVisibility(live ? View.VISIBLE : View.GONE);
        d.setEnabled(stop, live);
        start.setText(live ? "Move to this location" : "Set mock location");
        d.setEnabled(start, selected != null);
    }

    // --- lifecycle -----------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(statusTick);
        ui.post(statusTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(statusTick);
    }

    @Override
    protected void onDestroy() {
        searchGeneration++;
        worker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
