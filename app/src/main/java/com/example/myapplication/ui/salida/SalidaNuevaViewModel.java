package com.example.myapplication.ui.salida;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;

import java.util.List;

/**
 * ViewModel de la pantalla "Salida Nueva".
 * Consulta productos de la BD local (Room) y delega el registro
 * del movimiento de SALIDA o MERMA al repositorio.
 */
public class SalidaNuevaViewModel extends AndroidViewModel {

    private final InventoryRepository repository;

    public SalidaNuevaViewModel(@NonNull Application application) {
        super(application);
        SessionManager session = SessionManager.getInstance(application);
        repository = InventoryRepository.getInstance(
            application,
            session.getUserId(),
            session.getFirebaseUid()
        );
    }

    /** Devuelve todos los productos del inventario local para el autocompletar. */
    public LiveData<List<ProductEntity>> getAllProducts() {
        return repository.getAllProducts();
    }

    /**
     * Registra una SALIDA de stock (o MERMA) para el producto indicado.
     *
     * @param productId     ID del producto afectado.
     * @param cantidad      Cantidad a descontar del stock.
     * @param tipoSalida    {@link MovementEntity#TYPE_SALIDA} o {@link MovementEntity#TYPE_MERMA}.
     * @param destinatario  Nombre del destinatario / cliente (se guarda en campo 'user').
     * @param notas         Observaciones adicionales.
     * @return LiveData con {@link Resource} que informa el resultado de la operación.
     */
    public LiveData<Resource<Void>> registrarSalida(
            int productId,
            int cantidad,
            String tipoSalida,
            String destinatario,
            String notas
    ) {
        return repository.registerMovement(productId, cantidad, tipoSalida, destinatario, notas);
    }
}
