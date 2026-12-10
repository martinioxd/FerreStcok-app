package com.example.myapplication.ui.salida;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.MovementEntity;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.network.PaymentRepository;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Pantalla "Salida Nueva" del Hub de Inventario.
 *
 * Permite al usuario:
 * 1. Buscar y seleccionar un producto del inventario local (Room).
 * 2. Elegir el tipo de salida: SALIDA normal o MERMA.
 * 3. Ingresar la cantidad y datos opcionales (destinatario, notas).
 * 4. Previsualizar el stock resultante antes de confirmar.
 * 5. Registrar el movimiento de salida, descontando el stock automáticamente.
 */
public class SalidaNuevaActivity extends AppCompatActivity {

    private SalidaNuevaViewModel viewModel;
    private PaymentRepository paymentRepository;
    private boolean checkingPayment;

    // ─── Lista local de productos para el buscador ───────────────────────────
    private List<ProductEntity> allProducts = new ArrayList<>();
    private ProductEntity selectedProduct = null;

    // ─── Vistas ──────────────────────────────────────────────────────────────
    private MaterialToolbar toolbar;

    // Sección búsqueda
    private AutoCompleteTextView actvProductSearch;

    // Card info producto seleccionado
    private View layoutProductSelected;
    private TextView tvSelectedProductName;
    private TextView tvSelectedProductCategory;
    private TextView tvSelectedProductStock;
    private TextView tvSelectedProductLocation;

    // Sección detalle salida
    private AutoCompleteTextView actvTipoSalida;
    private TextInputLayout tilCantidad;
    private TextInputEditText etCantidad;
    private TextInputLayout tilDestinatario;
    private TextInputEditText etDestinatario;
    private TextInputEditText etNotas;

    // Resumen
    private MaterialCardView cardResumen;
    private TextView tvResumenStockActual;
    private TextView tvResumenCantidad;
    private TextView tvResumenStockFinal;

    // Botón
    private MaterialButton btnRegistrarSalida;
    private MaterialButton btnCobrarKhipu;
    private MaterialButton btnConsultarPago;
    private MaterialButton btnCancelarPagoPendiente;

    // ─── Tipos de salida disponibles ─────────────────────────────────────────
    private static final String TIPO_SALIDA = "Salida de mercadería";
    private static final String TIPO_MERMA = "Merma / Pérdida";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_salida_nueva);

        initViews();
        initViewModel();
        SessionManager session = SessionManager.getInstance(this);
        paymentRepository = new PaymentRepository(this, session.getUserId(),
                session.getFirebaseUid());
        setupToolbar();
        setupTipoSalidaDropdown();
        setupProductSearch();
        setupListeners();
        observeViewModel();
        btnConsultarPago.setVisibility(View.VISIBLE);
        updatePendingCancellationVisibility();
    }

    @Override
    protected void onResume() {
        super.onResume();
        verifyLatestPendingPayment(false, false);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        verifyLatestPendingPayment(false, false);
    }

    // ─── Inicialización ──────────────────────────────────────────────────────

    private void initViews() {
        toolbar = findViewById(R.id.toolbar_salida);

        actvProductSearch = findViewById(R.id.actv_product_search);
        layoutProductSelected = findViewById(R.id.layout_product_selected);
        tvSelectedProductName = findViewById(R.id.tv_selected_product_name);
        tvSelectedProductCategory = findViewById(R.id.tv_selected_product_category);
        tvSelectedProductStock = findViewById(R.id.tv_selected_product_stock);
        tvSelectedProductLocation = findViewById(R.id.tv_selected_product_location);

        actvTipoSalida = findViewById(R.id.actv_tipo_salida);
        tilCantidad = findViewById(R.id.til_cantidad);
        etCantidad = findViewById(R.id.et_cantidad);
        tilDestinatario = findViewById(R.id.til_destinatario);
        etDestinatario = findViewById(R.id.et_destinatario);
        etNotas = findViewById(R.id.et_notas);

        cardResumen = findViewById(R.id.card_resumen);
        tvResumenStockActual = findViewById(R.id.tv_resumen_stock_actual);
        tvResumenCantidad = findViewById(R.id.tv_resumen_cantidad);
        tvResumenStockFinal = findViewById(R.id.tv_resumen_stock_final);

        btnRegistrarSalida = findViewById(R.id.btn_registrar_salida);
        btnCobrarKhipu = findViewById(R.id.btn_cobrar_khipu);
        btnConsultarPago = findViewById(R.id.btn_consultar_pago);
        btnCancelarPagoPendiente = findViewById(R.id.btn_cancelar_pago_pendiente);
    }

    private void initViewModel() {
        viewModel = new ViewModelProvider(this).get(SalidaNuevaViewModel.class);
    }

    private void setupToolbar() {
        toolbar.setNavigationOnClickListener(v -> onBackPressed());
    }

    /** Configura el dropdown de tipo de salida (SALIDA o MERMA). */
    private void setupTipoSalidaDropdown() {
        String[] tipos = { TIPO_SALIDA, TIPO_MERMA };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                R.layout.spinner_dropdown_item,
                tipos);
        actvTipoSalida.setAdapter(adapter);
        actvTipoSalida.setText(TIPO_SALIDA, false);
        actvTipoSalida.setOnClickListener(v -> actvTipoSalida.showDropDown());
        actvTipoSalida.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean esMerma = TIPO_MERMA.equals(s == null ? "" : s.toString());
                btnRegistrarSalida.setText(esMerma ? "REGISTRAR MERMA" : "REGISTRAR SALIDA");
                btnCobrarKhipu.setVisibility(esMerma ? View.GONE : View.VISIBLE);
            }
        });
    }

    /**
     * Configura el AutoCompleteTextView para buscar productos
     * en la lista cargada desde la BD local.
     */
    private void setupProductSearch() {
        actvProductSearch.setOnItemClickListener((parent, view, position, id) -> {
            ProductEntity producto = (ProductEntity) parent.getItemAtPosition(position);
            if (producto != null) {
                onProductSelected(producto);
            }
        });

        // Resetear la selección si el usuario borra el texto
        actvProductSearch.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s == null || s.toString().trim().isEmpty()) {
                    clearProductSelection();
                }
            }
        });
    }

    // ─── Listeners ───────────────────────────────────────────────────────────

    private void setupListeners() {
        // Actualizar resumen cuando cambia la cantidad
        etCantidad.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                tilCantidad.setError(null);
                updateResumen();
            }
        });

        // Botón principal
        btnRegistrarSalida.setOnClickListener(v -> validateAndRegister());
        btnCobrarKhipu.setOnClickListener(v -> createKhipuPayment());
        btnConsultarPago.setOnClickListener(v -> consultSavedPayment());
        btnCancelarPagoPendiente.setOnClickListener(v -> confirmCancelQueuedPayment());
    }

    // ─── Observadores ────────────────────────────────────────────────────────

    private void observeViewModel() {
        // Cargar la lista de productos en el AutoCompleteTextView usando el adapter
        // personalizado
        viewModel.getAllProducts().observe(this, products -> {
            if (products == null)
                return;
            allProducts = products;

            if (selectedProduct != null) {
                for (ProductEntity product : products) {
                    if (product.getId() == selectedProduct.getId()) {
                        selectedProduct = product;
                        tvSelectedProductStock.setText("Stock: " + product.getStock() + " uds");
                        updateResumen();
                        break;
                    }
                }
            }

            ProductAutoCompleteAdapter adapter = new ProductAutoCompleteAdapter(
                    SalidaNuevaActivity.this, products);
            actvProductSearch.setAdapter(adapter);
        });
    }

    // ─── Lógica de selección de producto ─────────────────────────────────────

    private void onProductSelected(ProductEntity product) {
        selectedProduct = product;
        layoutProductSelected.setVisibility(View.VISIBLE);
        tvSelectedProductName.setText(product.getName());
        tvSelectedProductCategory.setText(product.getCategory() != null ? product.getCategory() : "Sin categoría");
        tvSelectedProductStock.setText("Stock: " + product.getStock() + " uds");
        tvSelectedProductLocation.setText(product.getLocation() != null ? product.getLocation() : "");
        updateResumen();
    }

    private void clearProductSelection() {
        selectedProduct = null;
        layoutProductSelected.setVisibility(View.GONE);
        cardResumen.setVisibility(View.GONE);
    }

    /** Actualiza el panel de resumen con los valores actuales. */
    private void updateResumen() {
        if (selectedProduct == null) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        String cantStr = etCantidad.getText() != null ? etCantidad.getText().toString().trim() : "";
        if (cantStr.isEmpty()) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        int cantidad;
        try {
            cantidad = Integer.parseInt(cantStr);
        } catch (NumberFormatException e) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        if (cantidad <= 0) {
            cardResumen.setVisibility(View.GONE);
            return;
        }

        int stockActual = selectedProduct.getStock();
        int stockFinal = stockActual - cantidad;

        cardResumen.setVisibility(View.VISIBLE);
        tvResumenStockActual.setText(stockActual + " uds");
        tvResumenCantidad.setText("-" + cantidad + " uds");

        if (stockFinal < 0) {
            tvResumenStockFinal.setText("Stock insuficiente");
            tvResumenStockFinal.setTextColor(0xFFFF5252);
        } else {
            tvResumenStockFinal.setText(stockFinal + " uds");
            tvResumenStockFinal.setTextColor(stockFinal < ProductEntity.LOW_STOCK_THRESHOLD
                    ? 0xFFFF9800
                    : 0xFF4CAF50);
        }
    }

    // ─── Validación y registro ────────────────────────────────────────────────

    private void validateAndRegister() {
        Integer validatedQuantity = validateSaleQuantity();
        if (validatedQuantity == null)
            return;

        // Tipo de salida → convertir a constante del modelo
        String tipoTexto = actvTipoSalida.getText().toString();
        String tipoMovimiento = tipoTexto.equals(TIPO_MERMA)
                ? MovementEntity.TYPE_MERMA
                : MovementEntity.TYPE_SALIDA;

        String destinatario = etDestinatario.getText() != null
                ? etDestinatario.getText().toString().trim()
                : "";
        if (destinatario.isEmpty())
            destinatario = "Sin especificar";

        String notas = etNotas.getText() != null
                ? etNotas.getText().toString().trim()
                : "";

        // Registrar en BD local
        btnRegistrarSalida.setEnabled(false);
        btnRegistrarSalida.setText("Registrando…");

        final int cantidadFinal = validatedQuantity;
        viewModel.registrarSalida(
                selectedProduct.getId(),
                cantidadFinal,
                tipoMovimiento,
                destinatario,
                notas).observe(this, resource -> {
                    if (resource == null)
                        return;

                    if (resource.isLoading()) {
                        btnRegistrarSalida.setEnabled(false);
                        btnRegistrarSalida.setText("Registrando…");
                    } else {
                        btnRegistrarSalida.setEnabled(true);
                        btnRegistrarSalida.setText(
                                TIPO_MERMA.equals(actvTipoSalida.getText().toString())
                                        ? "REGISTRAR MERMA"
                                        : "REGISTRAR SALIDA");

                        if (resource.isSuccess()) {
                            Toast.makeText(this,
                                    "Salida registrada: " + cantidadFinal + " uds de " + selectedProduct.getName(),
                                    Toast.LENGTH_LONG).show();
                            finish();
                        } else if (resource.isError()) {
                            Snackbar.make(btnRegistrarSalida,
                                    resource.getMessage() != null
                                            ? resource.getMessage()
                                            : "Error al registrar la salida.",
                                    Snackbar.LENGTH_LONG).show();
                        }
                    }
                });
    }

    private Integer validateSaleQuantity() {
        if (selectedProduct == null) {
            Snackbar.make(btnRegistrarSalida,
                    "Debes seleccionar un producto primero.", Snackbar.LENGTH_LONG).show();
            return null;
        }

        String quantityText = etCantidad.getText() != null
                ? etCantidad.getText().toString().trim()
                : "";
        if (quantityText.isEmpty()) {
            tilCantidad.setError("Ingresa la cantidad a despachar");
            return null;
        }

        final int quantity;
        try {
            quantity = Integer.parseInt(quantityText);
        } catch (NumberFormatException error) {
            tilCantidad.setError("Cantidad inválida");
            return null;
        }

        if (quantity <= 0) {
            tilCantidad.setError("La cantidad debe ser mayor a 0");
            return null;
        }
        if (quantity > selectedProduct.getStock()) {
            tilCantidad.setError("Stock insuficiente (" + selectedProduct.getStock() + " disponibles)");
            return null;
        }

        tilCantidad.setError(null);
        return quantity;
    }

    private void createKhipuPayment() {
        if (!TIPO_SALIDA.equals(actvTipoSalida.getText().toString())) {
            Snackbar.make(btnCobrarKhipu, "Khipu solo está disponible para salidas de mercadería.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        Integer quantity = validateSaleQuantity();
        if (quantity == null)
            return;

        long amount;
        try {
            amount = BigDecimal.valueOf(selectedProduct.getPrice())
                    .multiply(BigDecimal.valueOf(quantity))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
        } catch (NumberFormatException | ArithmeticException error) {
            Snackbar.make(btnCobrarKhipu, "El precio del producto no es válido para cobrar.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        if (amount <= 0 || amount > Integer.MAX_VALUE) {
            Snackbar.make(btnCobrarKhipu,
                    "El total debe ser mayor a $0 y no puede superar el límite de pago.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        String productName = selectedProduct.getName() == null
                ? "producto"
                : selectedProduct.getName();
        String subjectPrefix = "Venta ferreStock - ";
        int maxProductNameLength = 255 - subjectPrefix.length();
        if (productName.length() > maxProductNameLength) {
            productName = productName.substring(0, maxProductNameLength);
        }
        String subject = subjectPrefix + productName;

        btnCobrarKhipu.setEnabled(false);
        btnCobrarKhipu.setText("CREANDO PAGO...");
        paymentRepository.createPayment((int) amount, subject, selectedProduct.getId(), quantity,
                new PaymentRepository.PaymentCallback() {
                    @Override
                    public void onCreated(PaymentEntity payment) {
                        restoreKhipuButton();
                        btnConsultarPago.setVisibility(View.VISIBLE);
                        btnCancelarPagoPendiente.setVisibility(View.GONE);
                        openPaymentUrl(payment.getPaymentUrl());
                    }

                    @Override
                    public void onQueued(PaymentEntity payment, String message) {
                        restoreKhipuButton();
                        btnConsultarPago.setVisibility(View.VISIBLE);
                        btnCancelarPagoPendiente.setVisibility(
                                payment.isInventoryProcessed() ? View.GONE : View.VISIBLE);
                        Toast.makeText(SalidaNuevaActivity.this, message, Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onError(String message) {
                        restoreKhipuButton();
                        Snackbar.make(btnCobrarKhipu, message, Snackbar.LENGTH_LONG).show();
                    }
                });
    }

    private void openPaymentUrl(String paymentUrl) {
        Uri uri = Uri.parse(paymentUrl);
        String scheme = uri.getScheme();
        if (uri.getHost() == null || scheme == null
                || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            Snackbar.make(btnCobrarKhipu,
                    "Khipu devolvió una URL de pago inválida.", Snackbar.LENGTH_LONG).show();
            return;
        }

        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException error) {
            Snackbar.make(btnCobrarKhipu,
                    "No hay un navegador disponible para abrir el pago.", Snackbar.LENGTH_LONG).show();
        }
    }

    private void restoreKhipuButton() {
        btnCobrarKhipu.setEnabled(true);
        btnCobrarKhipu.setText("COBRAR CON KHIPU");
    }

    private void consultSavedPayment() {
        verifyLatestPendingPayment(false, true);
    }

    private void updatePendingCancellationVisibility() {
        paymentRepository.hasCancelableQueuedPayment(cancelable -> btnCancelarPagoPendiente.setVisibility(
                cancelable ? View.VISIBLE : View.GONE));
    }

    private void confirmCancelQueuedPayment() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Cancelar venta pendiente")
                .setMessage("Se cancelará el intento de pago en cola. No se descontará stock.")
                .setNegativeButton("Volver", null)
                .setPositiveButton("Cancelar venta",
                        (dialog, which) -> paymentRepository.cancelLatestQueuedPayment((cancelled, message) -> {
                            if (cancelled) {
                                btnCancelarPagoPendiente.setVisibility(View.GONE);
                            }
                            Snackbar.make(btnCancelarPagoPendiente, message,
                                    Snackbar.LENGTH_LONG).show();
                        }))
                .show();
    }

    private void verifyLatestPendingPayment(boolean syncQueuedPayment, boolean showFeedback) {
        if (paymentRepository == null || checkingPayment)
            return;
        checkingPayment = true;
        btnConsultarPago.setEnabled(false);
        paymentRepository.verifyLatestPending(syncQueuedPayment,
                new PaymentRepository.StatusCallback() {
                    @Override
                    public void onVerified(PaymentEntity payment, boolean changed, boolean openPayment) {
                        checkingPayment = false;
                        btnConsultarPago.setEnabled(true);
                        if (openPayment && payment != null) {
                            btnCancelarPagoPendiente.setVisibility(View.GONE);
                            openPaymentUrl(payment.getPaymentUrl());
                            return;
                        }
                        if (payment == null) {
                            if (showFeedback) {
                                Snackbar.make(btnConsultarPago, "No hay pagos pendientes para consultar.",
                                        Snackbar.LENGTH_LONG).show();
                            }
                            return;
                        }
                        if (changed && ("PAGADO".equals(payment.getStatus())
                                || "RECHAZADO".equals(payment.getStatus()))) {
                            if ("PAGADO".equals(payment.getStatus())) {
                                String message = payment.isInventoryProcessed()
                                        ? "Pago confirmado"
                                        : "Pago confirmado, pero no se pudo descontar el stock.";
                                Toast.makeText(SalidaNuevaActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                            showPaymentReceipt(payment);
                            updatePendingCancellationVisibility();
                        } else if (showFeedback) {
                            Snackbar.make(btnConsultarPago, "El pago continúa pendiente en Khipu.",
                                    Snackbar.LENGTH_LONG).show();
                        }
                    }

                    @Override
                    public void onError(String message) {
                        checkingPayment = false;
                        btnConsultarPago.setEnabled(true);
                        Snackbar.make(btnConsultarPago, message, Snackbar.LENGTH_LONG).show();
                    }
                });
    }

    private void showPaymentReceipt(PaymentEntity payment) {
        String title = "PAGADO".equals(payment.getStatus())
                ? "Pago confirmado"
                : "Pago rechazado";
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage("Comprobante\n\n"
                        + "Transacción: " + payment.getTransactionId()
                        + "\nProducto / detalle: " + payment.getSubject()
                        + "\nMonto: $" + payment.getAmount()
                        + "\nEstado: " + payment.getStatus())
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    // ─── Clase auxiliar TextWatcher ───────────────────────────────────────────

    private static abstract class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void afterTextChanged(Editable s) {
        }
    }
}
