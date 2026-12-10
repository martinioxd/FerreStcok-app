package com.example.myapplication.ui.dashboard;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.SearchView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.ui.form.FormActivity;
import com.example.myapplication.ui.history.HistoryActivity;
import com.example.myapplication.ui.home.HomeActivity;
import com.example.myapplication.util.Resource;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;

/**
 * Pantalla Principal / Dashboard de Inventario.
 *
 * Muestra el listado de productos con búsqueda en tiempo real,
 * acceso a agregar productos mediante FAB, acceso al historial de movimientos
 * y opciones de edición, eliminación y registro de entradas/salidas/mermas.
 */
public class DashboardActivity extends AppCompatActivity implements ProductAdapter.OnProductClickListener {

    public static final String EXTRA_PRODUCT_ID = "extra_product_id";

    private InventoryViewModel viewModel;
    private ProductAdapter adapter;

    private MaterialToolbar toolbar;
    private SearchView searchView;
    private RecyclerView recyclerProducts;
    private View layoutEmptyState;
    private ExtendedFloatingActionButton fabAddProduct;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        initViews();
        initViewModel();
        setupToolbar();
        setupRecyclerView();
        setupSearchView();
        setupFab();

        if (getIntent() != null) {
            String query = getIntent().getStringExtra(HomeActivity.EXTRA_SEARCH_QUERY);
            if (query != null && !query.trim().isEmpty()) {
                searchView.setQuery(query, true);
                searchView.clearFocus();
                viewModel.setSearchQuery(query);
            } else if (getIntent().getBooleanExtra(HomeActivity.EXTRA_OPEN_SEARCH_FOCUS, false)) {
                searchView.setIconified(false);
                searchView.requestFocus();
            }
        }
    }

    private void initViews() {
        toolbar = findViewById(R.id.toolbar);
        searchView = findViewById(R.id.search_view);
        recyclerProducts = findViewById(R.id.recycler_products);
        layoutEmptyState = findViewById(R.id.layout_empty_state);
        fabAddProduct = findViewById(R.id.fab_add_product);
    }

    private void initViewModel() {
        viewModel = new ViewModelProvider(this).get(InventoryViewModel.class);

        // Observar lista de productos filtrada
        viewModel.filteredProducts.observe(this, products -> {
            if (products == null || products.isEmpty()) {
                layoutEmptyState.setVisibility(View.VISIBLE);
                recyclerProducts.setVisibility(View.GONE);
            } else {
                layoutEmptyState.setVisibility(View.GONE);
                recyclerProducts.setVisibility(View.VISIBLE);
                adapter.submitList(products);
            }
        });

        // Observar resultado de eliminaciones
        viewModel.getDeleteResult().observe(this, result -> {
            if (result != null && result.isSuccess()) {
                Snackbar.make(recyclerProducts, "Producto eliminado correctamente", Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    private void setupToolbar() {
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_history) {
                Intent intent = new Intent(DashboardActivity.this, HistoryActivity.class);
                startActivity(intent);
                return true;
            }
            return false;
        });
    }

    private void setupRecyclerView() {
        adapter = new ProductAdapter(this);
        recyclerProducts.setLayoutManager(new LinearLayoutManager(this));
        recyclerProducts.setAdapter(adapter);

        // Ocultar/mostrar FAB suavemente al scrollear
        recyclerProducts.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0 && fabAddProduct.isExtended()) {
                    fabAddProduct.shrink();
                } else if (dy < 0 && !fabAddProduct.isExtended()) {
                    fabAddProduct.extend();
                }
            }
        });
    }

    private void setupSearchView() {
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                viewModel.setSearchQuery(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                viewModel.setSearchQuery(newText);
                return true;
            }
        });
    }

    private void setupFab() {
        fabAddProduct.setOnClickListener(v -> {
            Intent intent = new Intent(DashboardActivity.this, FormActivity.class);
            startActivity(intent);
        });
    }

    // ─── Callbacks de interacción con productos ──────────────────────────────────

    @Override
    public void onProductClick(ProductEntity product) {
        // Clic simple: abrir formulario en modo edición
        openEditProduct(product);
    }

    @Override
    public void onProductLongClick(ProductEntity product) {
        // Clic largo: menú de opciones rápidas
        showProductOptionsDialog(product);
    }

    private void openEditProduct(ProductEntity product) {
        Intent intent = new Intent(DashboardActivity.this, FormActivity.class);
        intent.putExtra(EXTRA_PRODUCT_ID, product.getId());
        startActivity(intent);
    }

    private void showProductOptionsDialog(ProductEntity product) {
        String[] options = {"Editar Producto", "Registrar Movimiento (Stock / Merma)", "Eliminar Producto"};

        new MaterialAlertDialogBuilder(this)
                .setTitle(product.getName())
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            openEditProduct(product);
                            break;
                        case 1:
                            showRegisterMovementDialog(product);
                            break;
                        case 2:
                            confirmDeleteProduct(product);
                            break;
                    }
                })
                .show();
    }

    private void confirmDeleteProduct(ProductEntity product) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Eliminar Producto")
                .setMessage("¿Estás seguro de que deseas eliminar '" + product.getName() + "'?\nEsta acción no se puede deshacer.")
                .setPositiveButton("Eliminar", (dialog, which) -> {
                    viewModel.deleteProduct(product);
                    Snackbar.make(recyclerProducts, "Producto eliminado", Snackbar.LENGTH_LONG)
                            .setAction("Deshacer", v -> {
                                // Insertar de nuevo si el usuario toca Deshacer
                                product.setId(0); // ID nuevo
                                viewModel.registerMovement(product.getId(), 0, MovementEntity.TYPE_ENTRADA, "Admin", "Restaurado");
                            })
                            .show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void showRegisterMovementDialog(ProductEntity product) {
        // Crear un diálogo interactivo para registrar Entrada, Salida o Merma
        View dialogView = LayoutInflater.from(this).inflate(android.R.layout.simple_list_item_2, null);

        EditText inputQuantity = new EditText(this);
        inputQuantity.setHint("Cantidad (uds/bultos)");
        inputQuantity.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        EditText inputNotes = new EditText(this);
        inputNotes.setHint("Observación (opcional, ej. Daño en empaque)");

        EditText inputUser = new EditText(this);
        inputUser.setHint("Responsable (ej. Operador Bodega)");
        inputUser.setText("Admin");

        // Layout vertical para el diálogo
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 16);

        RadioGroup radioGroup = new RadioGroup(this);
        android.widget.RadioButton rbEntrada = new android.widget.RadioButton(this);
        rbEntrada.setText("Entrada (Suma stock)");
        rbEntrada.setId(View.generateViewId());
        rbEntrada.setChecked(true);

        android.widget.RadioButton rbSalida = new android.widget.RadioButton(this);
        rbSalida.setText("Salida (Resta stock)");
        rbSalida.setId(View.generateViewId());

        android.widget.RadioButton rbMerma = new android.widget.RadioButton(this);
        rbMerma.setText("Merma (Resta stock por daño/pérdida)");
        rbMerma.setId(View.generateViewId());

        radioGroup.addView(rbEntrada);
        radioGroup.addView(rbSalida);
        radioGroup.addView(rbMerma);

        layout.addView(radioGroup);
        layout.addView(inputQuantity);
        layout.addView(inputNotes);
        layout.addView(inputUser);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Ajustar Stock: " + product.getName())
                .setMessage("Stock actual: " + product.getStock() + " unidades")
                .setView(layout)
                .setPositiveButton("Registrar", (dialog, which) -> {
                    String qtyStr = inputQuantity.getText().toString().trim();
                    if (qtyStr.isEmpty()) {
                        Toast.makeText(this, "Ingresa una cantidad válida", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    int quantity = Integer.parseInt(qtyStr);
                    if (quantity <= 0) {
                        Toast.makeText(this, "La cantidad debe ser mayor a 0", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    int checkedId = radioGroup.getCheckedRadioButtonId();
                    String movementType = MovementEntity.TYPE_ENTRADA;
                    if (checkedId == rbSalida.getId()) {
                        movementType = MovementEntity.TYPE_SALIDA;
                    } else if (checkedId == rbMerma.getId()) {
                        movementType = MovementEntity.TYPE_MERMA;
                    }

                    String user = inputUser.getText().toString().trim();
                    if (user.isEmpty()) user = "Admin";
                    String notes = inputNotes.getText().toString().trim();

                    // Registrar movimiento en el ViewModel
                    viewModel.registerMovement(product.getId(), quantity, movementType, user, notes)
                            .observe(this, res -> {
                                if (res != null) {
                                    if (res.isSuccess()) {
                                        Toast.makeText(this, "Movimiento registrado con éxito", Toast.LENGTH_SHORT).show();
                                    } else if (res.isError()) {
                                        Toast.makeText(this, res.getMessage(), Toast.LENGTH_LONG).show();
                                    }
                                }
                            });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
