package com.example.myapplication.ui.history;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.ui.home.HomeActivity;
import com.example.myapplication.util.Resource;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

/**
 * Pantalla de Historial de Movimientos de Inventario (Auditoría / Mermas).
 *
 * Permite filtrar movimientos reactivamente mediante Chips:
 * - Todos
 * - Entradas
 * - Salidas
 * - Mermas
 *
 * También acepta un extra {@link HomeActivity#EXTRA_HISTORY_FILTER} con el
 * tipo de movimiento ({@link MovementEntity#TYPE_SALIDA} o
 * {@link MovementEntity#TYPE_MERMA}) para pre-filtrar al abrir desde el Hub.
 */
public class HistoryActivity extends AppCompatActivity {

    private HistoryViewModel viewModel;
    private MovementAdapter adapter;

    private MaterialToolbar toolbar;
    private ChipGroup chipGroupFilter;
    private View layoutHistoryEmpty;
    private RecyclerView recyclerMovements;
    private View progressHistory;
    private View filterContainer;
    private TextView sectionTitle;
    private TextView sectionDescription;
    private TextView sectionCount;
    private TextView emptyMessage;
    private List<MovementEntity> pendingMovements;
    private boolean firebaseSyncing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        initViews();
        initViewModel();
        setupToolbar();
        setupRecyclerView();
        applyInitialFilter();
        setupChipFilters();
        observeMovements();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (viewModel != null) {
            viewModel.cleanupNonPaidAndCancelledRecords();
        }
    }

    private void initViews() {
        toolbar           = findViewById(R.id.toolbar_history);
        chipGroupFilter   = findViewById(R.id.chip_group_filter);
        layoutHistoryEmpty = findViewById(R.id.layout_history_empty);
        recyclerMovements = findViewById(R.id.recycler_movements);
        progressHistory = findViewById(R.id.progress_history);
        filterContainer = findViewById(R.id.filter_container);
        sectionTitle = findViewById(R.id.tv_history_section_title);
        sectionDescription = findViewById(R.id.tv_history_section_description);
        sectionCount = findViewById(R.id.tv_history_section_count);
        emptyMessage = findViewById(R.id.tv_history_empty);
    }

    private void initViewModel() {
        viewModel = new ViewModelProvider(this).get(HistoryViewModel.class);
    }

    private void setupToolbar() {
        toolbar.setNavigationOnClickListener(v -> onBackPressed());
    }

    private void setupRecyclerView() {
        adapter = new MovementAdapter(this::onMovementClicked);
        recyclerMovements.setLayoutManager(new LinearLayoutManager(this));
        recyclerMovements.setItemAnimator(null);
        recyclerMovements.setAdapter(adapter);
    }

    private void onMovementClicked(MovementEntity movement) {
        if (!MovementEntity.TYPE_SALIDA.equals(movement.getMovementType())) return;
        if (movement.isCancelled()) {
            Toast.makeText(this, "Esta salida ya está anulada.", Toast.LENGTH_SHORT).show();
            return;
        }
        String notes = movement.getNotes();
        if (notes != null && notes.startsWith("Pago ")) {
            new AlertDialog.Builder(this)
                    .setTitle("Salida vinculada a Khipu")
                    .setMessage(
                            "No se puede anular desde el inventario: esto no cancela ni " +
                                    "reembolsa el pago. Gestiona primero la operación en Khipu."
                    )
                    .setPositiveButton("Entendido", null)
                    .show();
            return;
        }

        String[] reasons = {
                "No pagada",
                "Pedido equivocado",
                "Cliente canceló el pedido",
                "Otro motivo"
        };
        new AlertDialog.Builder(this)
                .setTitle("Anular salida")
                .setItems(reasons, (dialog, selected) -> {
                    if (selected == reasons.length - 1) {
                        promptForOtherReason(movement);
                    } else {
                        confirmOutputCancellation(movement, reasons[selected]);
                    }
                })
                .setNegativeButton("Volver", null)
                .show();
    }

    private void promptForOtherReason(MovementEntity movement) {
        EditText reasonInput = new EditText(this);
        reasonInput.setHint("Motivo de anulación");
        reasonInput.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Otro motivo")
                .setView(reasonInput)
                .setNegativeButton("Volver", null)
                .setPositiveButton("Continuar", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    String reason = reasonInput.getText().toString().trim();
                    if (reason.isEmpty()) {
                        reasonInput.setError("Escribe el motivo");
                    } else if (reason.length() > 120) {
                        reasonInput.setError("Máximo 120 caracteres");
                    } else {
                        dialog.dismiss();
                        confirmOutputCancellation(movement, reason);
                    }
                }));
        dialog.show();
    }

    private void confirmOutputCancellation(MovementEntity movement, String reason) {
        new AlertDialog.Builder(this)
                .setTitle("Confirmar anulación")
                .setMessage(
                        "Se repondrán " + movement.getQuantity() + " unidades de " +
                                movement.getProductName() +
                                " al stock actual. El registro quedará en el historial con " +
                                "el motivo: " + reason + "."
                )
                .setNegativeButton("Volver", null)
                .setPositiveButton("Anular y reponer stock", (dialog, which) ->
                        cancelOutputMovement(movement, reason))
                .show();
    }

    private void cancelOutputMovement(MovementEntity movement, String reason) {
        LiveData<Resource<Void>> operation =
                viewModel.cancelOutputMovement(movement.getId(), reason);
        Observer<Resource<Void>> observer = new Observer<Resource<Void>>() {
            @Override
            public void onChanged(Resource<Void> result) {
                if (result == null || result.isLoading()) return;
                operation.removeObserver(this);
                if (result.isSuccess()) {
                    Toast.makeText(
                            HistoryActivity.this,
                            "Salida anulada y stock repuesto.",
                            Toast.LENGTH_LONG
                    ).show();
                } else {
                    Toast.makeText(
                            HistoryActivity.this,
                            result.getMessage() == null
                                    ? "No se pudo anular la salida."
                                    : result.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                }
            }
        };
        operation.observe(this, observer);
    }

    private void setupChipFilters() {
        chipGroupFilter.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            showHistoryLoading();

            int checkedId = checkedIds.get(0);
            if (checkedId == R.id.chip_all) {
                viewModel.showAll();
            } else if (checkedId == R.id.chip_entrada) {
                viewModel.filterByEntrada();
            } else if (checkedId == R.id.chip_salida) {
                viewModel.filterBySalida();
            } else if (checkedId == R.id.chip_merma) {
                viewModel.filterByMerma();
            }
        });
    }

    /**
     * Si la Activity se inició desde el Hub con un filtro específico
     * (SALIDA o MERMA), aplica ese filtro y marca el chip correspondiente.
     */
    private void applyInitialFilter() {
        String filter = getIntent().getStringExtra(HomeActivity.EXTRA_HISTORY_FILTER);
        if (filter == null) {
            viewModel.showAll();
            configureSection(
                    "Movimientos",
                    "Entradas, salidas y ajustes del inventario",
                    "No hay movimientos registrados aún.",
                    R.color.md_primary
            );
            return;
        }

        switch (filter) {
            case MovementEntity.TYPE_SALIDA:
                Chip chipSalida = findViewById(R.id.chip_salida);
                if (chipSalida != null) chipSalida.setChecked(true);
                viewModel.filterBySalida();
                configureSection(
                        "Salidas",
                        "Despachos de productos y entregas realizadas",
                        "No hay salidas registradas aún.",
                        R.color.color_salida
                );
                break;
            case MovementEntity.TYPE_MERMA:
                Chip chipMerma = findViewById(R.id.chip_merma);
                if (chipMerma != null) chipMerma.setChecked(true);
                viewModel.filterByMerma();
                configureSection(
                        "Mermas",
                        "Pérdidas, daños y ajustes por merma",
                        "No hay mermas registradas aún.",
                        R.color.color_merma
                );
                break;
            case MovementEntity.TYPE_ENTRADA:
                Chip chipEntrada = findViewById(R.id.chip_entrada);
                if (chipEntrada != null) chipEntrada.setChecked(true);
                viewModel.filterByEntrada();
                break;
            default:
                viewModel.showAll();
                configureSection(
                        "Movimientos",
                        "Entradas, salidas y ajustes del inventario",
                        "No hay movimientos registrados aún.",
                        R.color.md_primary
                );
                break;
        }
    }

    private void configureSection(
            String title,
            String description,
            String emptyText,
            int accentColor
    ) {
        toolbar.setTitle(title);
        sectionTitle.setText(title);
        sectionDescription.setText(description);
        emptyMessage.setText(emptyText);
        sectionTitle.setTextColor(ContextCompat.getColor(this, accentColor));
        sectionCount.setTextColor(ContextCompat.getColor(this, accentColor));
        filterContainer.setVisibility(
                "Movimientos".equals(title) ? View.VISIBLE : View.GONE);
    }

    private void observeMovements() {
        viewModel.firebaseSyncState.observe(this, syncing -> {
            firebaseSyncing = Boolean.TRUE.equals(syncing);
            renderMovementsWhenReady();
        });
        viewModel.filteredMovements.observe(this, movements -> {
            if (movements == null) return;
            pendingMovements = movements;
            renderMovementsWhenReady();
        });
    }

    private void showHistoryLoading() {
        progressHistory.setVisibility(View.VISIBLE);
        layoutHistoryEmpty.setVisibility(View.GONE);
        recyclerMovements.setVisibility(View.GONE);
    }

    private void renderMovementsWhenReady() {
        if (pendingMovements == null
                || (firebaseSyncing && pendingMovements.isEmpty())) {
            showHistoryLoading();
            return;
        }

        List<MovementEntity> movements = pendingMovements;
        adapter.submitList(movements, () -> {
            if (pendingMovements == movements
                    && !(firebaseSyncing && movements.isEmpty())) {
                showMovementResults(movements);
            }
        });
    }

    private void showMovementResults(List<MovementEntity> movements) {
        boolean isEmpty = movements.isEmpty();
        progressHistory.setVisibility(View.GONE);
        layoutHistoryEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        recyclerMovements.setVisibility(isEmpty ? View.GONE : View.VISIBLE);

        int count = movements.size();
        sectionCount.setText(count + (count == 1 ? " registro" : " registros"));
    }
}
