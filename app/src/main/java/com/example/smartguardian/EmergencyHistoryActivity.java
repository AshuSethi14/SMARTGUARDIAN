package com.example.smartguardian;

import android.database.Cursor;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class EmergencyHistoryActivity extends AppCompatActivity {

    private DatabaseHelper dbHelper;
    private RecyclerView rvHistory;
    private List<HistoryItem> historyList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_emergency_history);

        Toolbar toolbar = findViewById(R.id.historyToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        rvHistory = findViewById(R.id.rvHistory);
        rvHistory.setLayoutManager(new LinearLayoutManager(this));
        dbHelper = new DatabaseHelper(this);
        historyList = new ArrayList<>();

        loadHistory();
    }

    private void loadHistory() {
        Cursor cursor = dbHelper.getAllData();
        if (cursor.getCount() == 0) {
            Toast.makeText(this, "No records found", Toast.LENGTH_SHORT).show();
            return;
        }

        while (cursor.moveToNext()) {
            historyList.add(new HistoryItem(
                    cursor.getString(1), // Time
                    cursor.getString(2), // Type
                    cursor.getString(3)  // ESS
            ));
        }
        cursor.close();

        HistoryAdapter adapter = new HistoryAdapter(historyList);
        rvHistory.setAdapter(adapter);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // Data Model
    private static class HistoryItem {
        String dateTime, type, ess;
        HistoryItem(String dateTime, String type, String ess) {
            this.dateTime = dateTime;
            this.type = type;
            this.ess = ess;
        }
    }

    // Adapter Class
    private static class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.ViewHolder> {
        private final List<HistoryItem> list;

        HistoryAdapter(List<HistoryItem> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_emergency_history, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            HistoryItem item = list.get(position);
            holder.tvType.setText(item.type);
            holder.tvEss.setText("ESS: " + item.ess);
            holder.tvDateTime.setText(item.dateTime);
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvType, tvEss, tvDateTime;
            ViewHolder(View itemView) {
                super(itemView);
                tvType = itemView.findViewById(R.id.tvHistoryType);
                tvEss = itemView.findViewById(R.id.tvHistoryEss);
                tvDateTime = itemView.findViewById(R.id.tvHistoryDateTime);
            }
        }
    }
}