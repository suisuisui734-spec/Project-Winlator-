package com.winlator.cmod;

import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;

/** Opens the existing editor for the container currently running in the X server session. */
public final class ContainerSettingsActivity extends AppCompatActivity {
    public static final String EXTRA_CONTAINER_ID = "container_id";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(R.style.AppTheme_Dark);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.container_settings_activity);

        Toolbar toolbar = findViewById(R.id.ContainerSettingsToolbar);
        setSupportActionBar(toolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.container_settings);
            actionBar.setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(view -> finish());

        int containerId = getIntent().getIntExtra(EXTRA_CONTAINER_ID, -1);
        ContainerManager manager = new ContainerManager(this);
        Container activeContainer = manager.getContainerById(containerId);
        if (activeContainer == null) {
            Toast.makeText(this, "Container aktif tidak ditemukan.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.ContainerSettingsFragmentContainer, new ContainerDetailFragment(containerId))
                    .commit();
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
