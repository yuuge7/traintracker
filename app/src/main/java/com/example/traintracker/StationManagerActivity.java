package com.example.traintracker;

import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StationManagerActivity extends AppCompatActivity {

    /** Longer than any line in the country, and short enough that the figure always fits an int. */
    private static final int MAX_KM_DIGITS = 4;

    TrainDao trainDao;
    EditText etNewStation;
    TextView btnAddStation, btnSaveAllDistances;
    Spinner spinnerBaseStation;
    LinearLayout layoutDistancesContainer;

    Map<String, EditText> distanceInputs = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_station_manager);

        trainDao = AppDatabase.getInstance(this).trainDao();

        etNewStation = findViewById(R.id.etNewStation);
        btnAddStation = findViewById(R.id.btnAddStation);
        spinnerBaseStation = findViewById(R.id.spinnerBaseStation);
        layoutDistancesContainer = findViewById(R.id.layoutDistancesContainer);
        btnSaveAllDistances = findViewById(R.id.btnSaveAllDistances);

        loadStationsIntoSpinner(null);

        spinnerBaseStation.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String selectedStation = parent.getItemAtPosition(position).toString();
                buildDistancesList(selectedStation);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        btnAddStation.setOnClickListener(v -> {
            String newStation = etNewStation.getText().toString().trim();
            if (newStation.isEmpty()) {
                Toast.makeText(this, R.string.stations_msg_empty_name, Toast.LENGTH_SHORT).show();
                return;
            }

            // The built-in stations are not in the table, so its unique index cannot catch those.
            boolean success = !stationExists(newStation)
                    && trainDao.insertStation(new Station(newStation)) != -1;
            if (success) {
                Toast.makeText(this, R.string.stations_msg_added, Toast.LENGTH_SHORT).show();
                etNewStation.setText("");
                loadStationsIntoSpinner(newStation);
            } else {
                Toast.makeText(this, R.string.stations_msg_duplicate, Toast.LENGTH_SHORT).show();
            }
        });

        btnSaveAllDistances.setOnClickListener(v -> {
            if (spinnerBaseStation.getSelectedItem() == null) return;
            String baseStation = spinnerBaseStation.getSelectedItem().toString();

            int savedCount = 0;
            int clearedCount = 0;

            for (Map.Entry<String, EditText> entry : distanceInputs.entrySet()) {
                String otherStation = entry.getKey();
                String kmStr = entry.getValue().getText().toString().trim();
                int km = kmStr.isEmpty() ? 0 : Integer.parseInt(kmStr);

                if (km > 0) {
                    trainDao.setDistance(baseStation, otherStation, km);
                    savedCount++;
                } else if (trainDao.getDistance(baseStation, otherStation) != null) {
                    // Emptying a field is how a distance entered by mistake is taken back.
                    trainDao.setDistance(baseStation, otherStation, null);
                    clearedCount++;
                }
            }

            if (savedCount == 0 && clearedCount == 0) {
                Toast.makeText(this, R.string.stations_msg_none_filled, Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this, getString(R.string.stations_msg_saved, savedCount), Toast.LENGTH_SHORT).show();
            // A cleared distance on a built-in route goes back to its original figure.
            if (clearedCount > 0) buildDistancesList(baseStation);
        });
    }

    private List<String> getCombinedStations() {
        List<String> combined = new ArrayList<>();
        combined.add(getString(R.string.bucuresti));
        combined.add(getString(R.string.targoviste));
        combined.add(getString(R.string.titu));
        combined.add(getString(R.string.gaesti));
        combined.add(getString(R.string.pitesti));
        combined.add(getString(R.string.vulcana_pandele));
        combined.add(getString(R.string.pietrosita));

        List<String> dynamicStations = trainDao.getAllStationNames();
        for (String s : dynamicStations) {
            if (!combined.contains(s)) {
                combined.add(s);
            }
        }
        return combined;
    }

    private boolean stationExists(String name) {
        String folded = Text.fold(name);
        for (String station : getCombinedStations()) {
            if (Text.fold(station).equals(folded)) return true;
        }
        return false;
    }

    private void loadStationsIntoSpinner(String stationToSelect) {
        List<String> allStations = getCombinedStations();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, allStations);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerBaseStation.setAdapter(adapter);

        if (stationToSelect != null && allStations.contains(stationToSelect)) {
            spinnerBaseStation.setSelection(adapter.getPosition(stationToSelect));
        }
    }

    private void buildDistancesList(String baseStation) {
        layoutDistancesContainer.removeAllViews();
        distanceInputs.clear();

        List<String> allStations = getCombinedStations();

        int inkPrimary = ContextCompat.getColor(this, R.color.ink);
        int inkFaint = ContextCompat.getColor(this, R.color.ink_faint);

        for (String otherStation : allStations) {
            if (otherStation.equals(baseStation)) continue;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dpToPx(6), 0, dpToPx(6));
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvStation = new TextView(this);
            tvStation.setText(otherStation);
            tvStation.setTextSize(16f);
            tvStation.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",
                    android.graphics.Typeface.BOLD));
            tvStation.setTextColor(inkPrimary);

            LinearLayout.LayoutParams tvParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tvStation.setLayoutParams(tvParams);

            EditText etKm = new EditText(this);
            etKm.setHint(R.string.lbl_km);
            etKm.setInputType(InputType.TYPE_CLASS_NUMBER);
            etKm.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_KM_DIGITS)});
            etKm.setId(View.generateViewId());
            tvStation.setLabelFor(etKm.getId());
            etKm.setGravity(Gravity.CENTER);

            etKm.setTextColor(inkPrimary);
            etKm.setHintTextColor(inkFaint);
            etKm.setTypeface(android.graphics.Typeface.MONOSPACE);
            etKm.setBackgroundResource(R.drawable.bg_well);
            etKm.setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8));

            LinearLayout.LayoutParams etParams = new LinearLayout.LayoutParams(dpToPx(88), dpToPx(48));
            etKm.setLayoutParams(etParams);

            // INTEGRARE DE PRECOMPLETARE CORECTĂ (Verifică DB + Fallback pe Hardcoded)
            int existingKm = getDistanceFromDB(baseStation, otherStation);
            if (existingKm > 0) {
                etKm.setText(String.valueOf(existingKm));
            }

            row.addView(tvStation);
            row.addView(etKm);
            layoutDistancesContainer.addView(row);

            distanceInputs.put(otherStation, etKm);
        }
    }

    private int getDistanceFromDB(String s1, String s2) {
        Integer kmObj = trainDao.getDistance(s1, s2);
        int km = kmObj != null ? kmObj : 0;

        // 2. NOU: Dacă e 0, verificăm dacă este una dintre distanțele hardcodate originale
        if (km == 0) {
            km = getHardcodedDistance(s1, s2);
        }
        return km;
    }

    // Listă secundară de verificare pentru a precompleta distanțele de bază
    private int getHardcodedDistance(String s1, String s2) {
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.targoviste))) return 80;
        if (isRoute(s1, s2, getString(R.string.targoviste), getString(R.string.titu))) return 32;
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.titu))) return 48;
        if (isRoute(s1, s2, getString(R.string.targoviste), getString(R.string.vulcana_pandele))) return 13;
        if (isRoute(s1, s2, getString(R.string.targoviste), getString(R.string.pietrosita))) return 35;
        if (isRoute(s1, s2, getString(R.string.vulcana_pandele), getString(R.string.pietrosita))) return 22;
        if (isRoute(s1, s2, getString((R.string.titu)), getString(R.string.pitesti))) return 60;
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.pitesti))) return 108;
        if (isRoute(s1, s2, getString(R.string.titu), getString(R.string.gaesti))) return 22;
        if (isRoute(s1, s2, getString(R.string.gaesti), getString(R.string.pitesti))) return 38;
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.gaesti))) return 70;
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.pietrosita))) return 115;
        if (isRoute(s1, s2, getString(R.string.bucuresti), getString(R.string.vulcana_pandele))) return 93;
        return 0;
    }

    private boolean isRoute(String s1, String s2, String f1, String f2) {
        return (s1.equals(f1) && s2.equals(f2)) || (s1.equals(f2) && s2.equals(f1));
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round((float) dp * density);
    }
}