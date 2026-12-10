package com.example.myapplication.ui.dashboard;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;

import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;

import java.util.List;

/**
 * ViewModel para la pantalla Dashboard (Lista de inventario).
 *
 * Extiende AndroidViewModel para tener acceso al Application Context,
 * necesario para inicializar el repositorio sin retener una Activity.
 *
 * Responsabilidades:
 * - Exponer el inventario completo como LiveData observable.
 * - Gestionar el estado del SearchView (filtrado reactivo).
 * - Delegar inserción, actualización y eliminación al repositorio.
 * - Sobrevivir a cambios de configuración (rotación de pantalla).
 */
public class InventoryViewModel extends AndroidViewModel {

    private final InventoryRepository repository;

    // ─── Estado del Buscador ─────────────────────────────────────────────────────

    /**
     * Texto actual del SearchView. Cada vez que cambia, 'filteredProducts'
     * se actualiza automáticamente via Transformations.switchMap.
     */
    private final MutableLiveData<String> searchQuery = new MutableLiveData<>("");

    /**
     * Lista de productos filtrada por el texto de búsqueda actual.
     * Si el query está vacío, devuelve todos los productos.
     * Se actualiza automáticamente cuando cambia 'searchQuery'.
     */
    public final LiveData<List<ProductEntity>> filteredProducts;

    // ─── Estado de Operaciones ───────────────────────────────────────────────────

    /**
     * Resultado de la última operación de eliminación.
     * La UI observa esto para mostrar un Snackbar de confirmación.
     */
    private final MutableLiveData<Resource<Void>> deleteResult = new MutableLiveData<>();

    // ─── Constructor ─────────────────────────────────────────────────────────────

    public InventoryViewModel(@NonNull Application application) {
        super(application);
        SessionManager session = SessionManager.getInstance(application);
        repository = InventoryRepository.getInstance(
            application,
            session.getUserId(),
            session.getFirebaseUid()
        );

        // switchMap: cada vez que searchQuery cambia, cancela la consulta
        // anterior y lanza una nueva. Room notifica cambios automáticamente.
        filteredProducts = Transformations.switchMap(searchQuery, query -> {
            if (query == null || query.trim().isEmpty()) {
                return repository.getAllProducts();
            } else {
                return repository.searchProducts(query.trim());
            }
        });
    }

    // ─── Métodos Públicos — Búsqueda ─────────────────────────────────────────────

    /**
     * Actualiza el texto de búsqueda. Llamar desde el SearchView.OnQueryTextListener.
     * El cambio se propaga automáticamente a 'filteredProducts'.
     *
     * @param query Texto ingresado por el usuario. Puede ser null o vacío.
     */
    public void setSearchQuery(String query) {
        searchQuery.setValue(query != null ? query : "");
    }

    /**
     * Limpia el filtro de búsqueda y muestra todos los productos.
     */
    public void clearSearch() {
        searchQuery.setValue("");
    }

    // ─── Métodos Públicos — CRUD ─────────────────────────────────────────────────

    /**
     * Elimina un producto del inventario.
     * Los movimientos asociados se eliminan en cascada (ForeignKey).
     *
     * @param product Producto a eliminar.
     */
    public void deleteProduct(ProductEntity product) {
        repository.deleteProduct(product);
    }

    /**
     * Registra un movimiento de stock (entrada, salida o merma).
     * Actualiza el stock Y crea el registro de auditoría automáticamente.
     *
     * @param productId    ID del producto.
     * @param quantity     Cantidad a mover.
     * @param movementType Tipo: MovementEntity.TYPE_ENTRADA / SALIDA / MERMA.
     * @param user         Nombre del usuario.
     * @param notes        Observación opcional.
     * @return LiveData con el resultado de la operación.
     */
    public LiveData<Resource<Void>> registerMovement(
            int productId, int quantity, String movementType, String user, String notes
    ) {
        return repository.registerMovement(productId, quantity, movementType, user, notes);
    }

    // ─── Getters de LiveData ─────────────────────────────────────────────────────

    /** @return LiveData con productos con stock crítico (< umbral). */
    public LiveData<List<ProductEntity>> getLowStockProducts() {
        return repository.getLowStockProducts();
    }

    /** @return LiveData con el resultado de la última eliminación. */
    public LiveData<Resource<Void>> getDeleteResult() {
        return deleteResult;
    }

    /** @return Texto de búsqueda actual. */
    public String getCurrentSearchQuery() {
        String val = searchQuery.getValue();
        return val != null ? val : "";
    }
}
