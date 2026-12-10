package com.example.myapplication.ui.history;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Resource;

import java.util.List;

/**
 * ViewModel para la pantalla de Historial de Movimientos (Auditoría / Mermas).
 *
 * Gestiona el filtrado reactivo del historial por tipo de movimiento.
 * El usuario puede alternar entre "Todos", "Entradas", "Salidas" y "Mermas"
 * usando botones o chips en la UI, y la lista se actualiza automáticamente.
 *
 * El filtro de fechas está preparado como funcionalidad extendida.
 */
public class HistoryViewModel extends AndroidViewModel {

    private final InventoryRepository repository;

    // ─── Constante de filtro "Todos" ─────────────────────────────────────────────
    /** Valor especial del filtro que indica "mostrar todos los tipos". */
    public static final String FILTER_ALL = "ALL";

    // ─── Estado del Filtro Activo ────────────────────────────────────────────────

    /**
     * Tipo de movimiento actualmente seleccionado como filtro.
     * Valores posibles:
     * - FILTER_ALL          → todos los movimientos
     * - MovementEntity.TYPE_ENTRADA → solo entradas
     * - MovementEntity.TYPE_SALIDA  → solo salidas
     * - MovementEntity.TYPE_MERMA   → solo mermas
     */
    private final MutableLiveData<String> activeFilter = new MutableLiveData<>(FILTER_ALL);

    /**
     * Lista de movimientos filtrada según 'activeFilter'.
     * Se actualiza automáticamente cada vez que cambia el filtro O cuando
     * se insertan nuevos movimientos en la BD (Room notifica los cambios).
     */
    public final LiveData<List<MovementEntity>> filteredMovements;
    public final LiveData<Boolean> firebaseSyncState;

    // ─── Estado del Filtro de Fechas ──────────────────────────────────────────────

    /** Timestamp de inicio del rango de fechas seleccionado. 0 = sin límite. */
    private final MutableLiveData<Long> dateFilterStart = new MutableLiveData<>(0L);

    /** Timestamp de fin del rango de fechas seleccionado. 0 = sin límite. */
    private final MutableLiveData<Long> dateFilterEnd = new MutableLiveData<>(0L);

    // ─── Constructor ─────────────────────────────────────────────────────────────

    public HistoryViewModel(@NonNull Application application) {
        super(application);
        SessionManager session = SessionManager.getInstance(application);
        repository = InventoryRepository.getInstance(
            application,
            session.getUserId(),
            session.getFirebaseUid()
        );
        firebaseSyncState = repository.getFirebaseSyncState();

        // switchMap: al cambiar 'activeFilter', cancela la consulta anterior
        // y emite los resultados de la nueva consulta.
        filteredMovements = Transformations.switchMap(activeFilter, filter -> {
            if (filter == null || FILTER_ALL.equals(filter)) {
                return repository.getAllMovements();
            } else {
                return repository.getMovementsByType(filter);
            }
        });
    }

    // ─── Control del Filtro de Tipo ──────────────────────────────────────────────

    /**
     * Muestra TODOS los movimientos (sin filtro de tipo).
     */
    public void showAll() {
        activeFilter.setValue(FILTER_ALL);
    }

    public void cleanupNonPaidAndCancelledRecords() {
        repository.cleanupNonPaidAndCancelledRecords();
    }

    /**
     * Filtra para mostrar solo ENTRADAS.
     */
    public void filterByEntrada() {
        activeFilter.setValue(MovementEntity.TYPE_ENTRADA);
    }

    /**
     * Filtra para mostrar solo SALIDAS.
     */
    public void filterBySalida() {
        activeFilter.setValue(MovementEntity.TYPE_SALIDA);
    }

    /**
     * Filtra para mostrar solo MERMAS.
     */
    public void filterByMerma() {
        activeFilter.setValue(MovementEntity.TYPE_MERMA);
    }

    public LiveData<Resource<Void>> cancelOutputMovement(int movementId, String reason) {
        return repository.cancelOutputMovement(movementId, reason);
    }

    /**
     * Establece el filtro de tipo directamente por string.
     * Útil para restaurar el filtro guardado en savedInstanceState.
     *
     * @param filterType FILTER_ALL, TYPE_ENTRADA, TYPE_SALIDA o TYPE_MERMA.
     */
    public void setActiveFilter(String filterType) {
        activeFilter.setValue(filterType);
    }

    // ─── Control del Filtro de Fechas ─────────────────────────────────────────────

    /**
     * Establece el rango de fechas para filtrar movimientos.
     * Expuesto para uso futuro con un DatePickerDialog.
     *
     * @param startTimestamp Inicio del rango en milisegundos.
     * @param endTimestamp   Fin del rango en milisegundos.
     * @return LiveData con movimientos en el rango dado.
     */
    public LiveData<List<MovementEntity>> filterByDateRange(
            long startTimestamp, long endTimestamp
    ) {
        dateFilterStart.setValue(startTimestamp);
        dateFilterEnd.setValue(endTimestamp);
        return repository.getMovementsByDateRange(startTimestamp, endTimestamp);
    }

    // ─── Getters de LiveData ─────────────────────────────────────────────────────

    /**
     * @return LiveData con los movimientos de un producto específico.
     *         Útil si se quiere mostrar el historial desde el detalle de un producto.
     */
    public LiveData<List<MovementEntity>> getMovementsByProduct(int productId) {
        return repository.getMovementsByProduct(productId);
    }

    /** @return El filtro activo actualmente (String). */
    public String getActiveFilterValue() {
        String val = activeFilter.getValue();
        return val != null ? val : FILTER_ALL;
    }

    /** @return LiveData del filtro activo (para que la UI pueda observarlo y sincronizar chips). */
    public LiveData<String> getActiveFilter() {
        return activeFilter;
    }
}
