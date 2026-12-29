package com.example.myapplication.ui.salida;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.util.InventoryNumberUtils;
import com.example.myapplication.util.Resource;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SalidaNuevaActivity extends AppCompatActivity {
    private static final String TIPO_SALIDA = "Salida de mercadería";
    private static final String TIPO_MERMA = "Merma / Pérdida";

    private SalidaNuevaViewModel viewModel;
    private List<ProductEntity> products = new ArrayList<>();
    private ProductEntity selectedProduct;

    private AutoCompleteTextView productSearch;
    private AutoCompleteTextView movementType;
    private TextInputLayout quantityLayout;
    private TextInputEditText quantityInput;
    private TextInputEditText recipientInput;
    private TextInputEditText notesInput;
    private View selectedProductCard;
    private TextView selectedName;
    private TextView selectedCategory;
    private TextView selectedStock;
    private TextView selectedLocation;
    private TextView summaryStock;
    private TextView summaryQuantity;
    private TextView summaryFinalStock;
    private MaterialButton registerButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_salida_nueva);

        initViews();
        viewModel = new ViewModelProvider(this).get(SalidaNuevaViewModel.class);
        setupToolbar();
        setupMovementTypes();
        setupProductSearch();
        setupQuantity();
        registerButton.setOnClickListener(view -> registerMovement());

        viewModel.getAllProducts().observe(this, allProducts -> {
            products = allProducts == null ? new ArrayList<>() : allProducts;
            updateProductAdapter();
        });
    }

    private void initViews() {
        productSearch = findViewById(R.id.actv_product_search);
        movementType = findViewById(R.id.actv_tipo_salida);
        quantityLayout = findViewById(R.id.til_cantidad);
        quantityInput = findViewById(R.id.et_cantidad);
        recipientInput = findViewById(R.id.et_destinatario);
        notesInput = findViewById(R.id.et_notas);
        selectedProductCard = findViewById(R.id.layout_product_selected);
        selectedName = findViewById(R.id.tv_selected_product_name);
        selectedCategory = findViewById(R.id.tv_selected_product_category);
        selectedStock = findViewById(R.id.tv_selected_product_stock);
        selectedLocation = findViewById(R.id.tv_selected_product_location);
        summaryStock = findViewById(R.id.tv_resumen_stock_actual);
        summaryQuantity = findViewById(R.id.tv_resumen_cantidad);
        summaryFinalStock = findViewById(R.id.tv_resumen_stock_final);
        registerButton = findViewById(R.id.btn_registrar_salida);
    }

    private void setupToolbar() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar_salida);
        toolbar.setNavigationOnClickListener(view -> finish());
    }

    private void setupMovementTypes() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{TIPO_SALIDA, TIPO_MERMA});
        movementType.setAdapter(adapter);
        movementType.setText(TIPO_SALIDA, false);
        movementType.setOnItemClickListener((parent, view, position, id) -> updateSummary());
    }

    private void setupProductSearch() {
        updateProductAdapter();
        productSearch.setOnItemClickListener((parent, view, position, id) -> {
            Object item = parent.getItemAtPosition(position);
            String name = item == null ? "" : item.toString();
            for (ProductEntity product : products) {
                if (name.equals(product.getName())) {
                    selectProduct(product);
                    break;
                }
            }
        });
    }

    private void updateProductAdapter() {
        List<String> names = new ArrayList<>();
        for (ProductEntity product : products) {
            names.add(product.getName());
        }
        productSearch.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, names));
    }

    private void selectProduct(ProductEntity product) {
        selectedProduct = product;
        selectedProductCard.setVisibility(View.VISIBLE);
        selectedName.setText(product.getName());
        selectedCategory.setText(product.getCategory());
        selectedStock.setText(product.getStock() + " uds");
        selectedLocation.setText(product.getLocation());
        updateSummary();
    }

    private void setupQuantity() {
        quantityInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSummary();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void updateSummary() {
        if (selectedProduct == null) {
            summaryStock.setText("--");
            summaryQuantity.setText("0 uds");
            summaryFinalStock.setText("--");
            registerButton.setText(TIPO_MERMA.equals(movementType.getText().toString())
                    ? "REGISTRAR MERMA"
                    : "REGISTRAR SALIDA");
            return;
        }

        int quantity = parseQuantity();
        int finalStock = Math.max(0, selectedProduct.getStock() - quantity);
        summaryStock.setText(selectedProduct.getStock() + " uds");
        summaryQuantity.setText(quantity + " uds");
        summaryFinalStock.setText(finalStock + " uds");
        registerButton.setText(TIPO_MERMA.equals(movementType.getText().toString())
                ? "REGISTRAR MERMA"
                : "REGISTRAR SALIDA");
    }

    private int parseQuantity() {
        Integer quantity = InventoryNumberUtils.parsePositiveQuantity(
                quantityInput.getText() == null
                        ? ""
                        : quantityInput.getText().toString());
        return quantity != null ? quantity : 0;
    }

    private void registerMovement() {
        if (selectedProduct == null) {
            Toast.makeText(this, "Selecciona un producto.", Toast.LENGTH_SHORT).show();
            return;
        }
        int quantity = parseQuantity();
        if (quantity <= 0) {
            quantityLayout.setError("Ingresa una cantidad mayor a 0");
            return;
        }
        quantityLayout.setError(null);

        String type = TIPO_MERMA.equals(movementType.getText().toString())
                ? MovementEntity.TYPE_MERMA
                : MovementEntity.TYPE_SALIDA;
        String recipient = recipientInput.getText() == null
                ? ""
                : recipientInput.getText().toString().trim();
        String notes = notesInput.getText() == null
                ? ""
                : notesInput.getText().toString().trim();

        registerButton.setEnabled(false);
        viewModel.registrarSalida(selectedProduct.getId(), quantity, type,
                        recipient.isEmpty() ? "Sistema" : recipient, notes)
                .observe(this, new Observer<Resource<Void>>() {
                    @Override
                    public void onChanged(Resource<Void> resource) {
                        if (resource == null || resource.isLoading()) return;
                        if (resource.isSuccess()) {
                            Toast.makeText(SalidaNuevaActivity.this,
                                    "Movimiento registrado.", Toast.LENGTH_LONG).show();
                            finish();
                        } else {
                            registerButton.setEnabled(true);
                            Toast.makeText(SalidaNuevaActivity.this,
                                    resource.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }
}
