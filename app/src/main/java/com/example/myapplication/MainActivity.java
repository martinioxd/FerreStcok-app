package com.example.myapplication;

import android.Manifest;
import android.content.ClipData;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.SaleMovementRow;
import com.example.myapplication.network.PaymentRepository;
import com.example.myapplication.network.RetrofitClient;
import com.example.myapplication.network.model.FinancialReportResponse;
import com.example.myapplication.network.model.HealthResponse;
import com.example.myapplication.reporting.PdfReportManager;
import com.example.myapplication.ui.home.HomeActivity;
import com.example.myapplication.util.SessionManager;

import java.io.IOException;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Currency;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends HomeActivity {
    private static final String TAG = "MainActivity";
    private static final int REQUEST_WRITE_DOWNLOADS = 941;

    private AppConfigManager config;
    private PaymentRepository paymentRepository;
    private PdfReportManager pdfReportManager;
    private int userId;
    private boolean exportPdfAfterPermission;

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing())
            return;

        config = new AppConfigManager(this);
        SessionManager session = SessionManager.getInstance(this);
        userId = session.getUserId();
        paymentRepository = new PaymentRepository(this, userId, session.getFirebaseUid());
        pdfReportManager = new PdfReportManager(this, userId);
        setupFinancialReportsCard();
        if (config.isUsingServerBackend())
            checkBackendHealth();
    }

    private void setupFinancialReportsCard() {
        View reportsCard = findViewById(R.id.card_informes);
        if (reportsCard == null) {
            Log.e(TAG, "No se encontró la tarjeta de reportes financieros.");
            return;
        }
        reportsCard.setOnClickListener(view -> loadFinancialReport());
    }

    private void loadFinancialReport() {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar calendar = Calendar.getInstance();
        String to = dateFormat.format(calendar.getTime());
        calendar.set(Calendar.DAY_OF_MONTH, 1);
        String from = dateFormat.format(calendar.getTime());

        if (config.isUsingServerBackend()) {
            loadBackendReport(from, to);
        } else {
            loadLocalReport(from, to);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (paymentRepository != null) {
            paymentRepository.verifyLatestPending(false, new PaymentRepository.StatusCallback() {
                @Override
                public void onVerified(PaymentEntity payment, boolean changed, boolean openPayment) {
                    if (!isFinishing() && changed && payment != null
                            && ("PAGADO".equalsIgnoreCase(payment.getStatus())
                                    || "PAID".equalsIgnoreCase(payment.getStatus()))) {
                        Toast.makeText(MainActivity.this,
                                "Pago Khipu confirmado y stock actualizado.",
                                Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onError(String message) {
                    Log.d(TAG, "Verificación automática en onResume: " + message);
                }
            });
        }

        android.content.SharedPreferences prefs = getSharedPreferences("ferrestock_migrations", MODE_PRIVATE);
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            com.example.myapplication.data.local.AppDatabase db = com.example.myapplication.data.local.AppDatabase
                    .getInstance(this);
            if (!prefs.getBoolean("fix_stock_108_to_78_done", false)) {
                db.productDao().updateStockWhereEquals(108, 78, System.currentTimeMillis());
                prefs.edit().putBoolean("fix_stock_108_to_78_done", true).apply();
            }
            if (!prefs.getBoolean("sync_cemento_stock_done", false)) {
                java.util.List<com.example.myapplication.data.local.entity.ProductEntity> products = db.productDao()
                        .getAllProductsSync();
                java.util.List<com.example.myapplication.data.local.entity.MovementEntity> movements = db.movementDao()
                        .getAllMovementsSyncByUser(userId);
                for (com.example.myapplication.data.local.entity.ProductEntity product : products) {
                    if (product.getName() != null
                            && product.getName().toLowerCase(Locale.ROOT).contains("cemento 25 kg")) {
                        com.example.myapplication.data.local.entity.MovementEntity lastSalida = null;
                        for (com.example.myapplication.data.local.entity.MovementEntity m : movements) {
                            if (m.getProductId() == product.getId()
                                    && com.example.myapplication.data.local.entity.MovementEntity.TYPE_SALIDA
                                            .equals(m.getMovementType())) {
                                if (lastSalida == null || m.getTimestamp() > lastSalida.getTimestamp()) {
                                    lastSalida = m;
                                }
                            }
                        }
                        if (lastSalida != null && product.getStock() != lastSalida.getStockAfter()) {
                            db.productDao().updateStock(
                                    product.getId(),
                                    lastSalida.getStockAfter(),
                                    System.currentTimeMillis());
                        } else if (lastSalida == null && product.getStock() == 108) {
                            db.productDao().updateStock(
                                    product.getId(),
                                    78,
                                    System.currentTimeMillis());
                        }
                    }
                }
                prefs.edit().putBoolean("sync_cemento_stock_done", true).apply();
            }
        });
    }

    private void loadBackendReport(String from, String to) {
        RetrofitClient.getApiService(config.getBackendBaseUrl()).getReportSummary(from, to)
                .enqueue(new Callback<FinancialReportResponse>() {
                    @Override
                    public void onResponse(
                            Call<FinancialReportResponse> call,
                            Response<FinancialReportResponse> response) {
                        if (isFinishing())
                            return;
                        if (!response.isSuccessful() || response.body() == null) {
                            showApiError("No se pudo cargar el reporte financiero.",
                                    response.code(), response.errorBody());
                            return;
                        }
                        FinancialReportResponse backendReport = response.body();
                        Calendar start = Calendar.getInstance();
                        start.set(Calendar.DAY_OF_MONTH, 1);
                        start.set(Calendar.HOUR_OF_DAY, 0);
                        start.set(Calendar.MINUTE, 0);
                        start.set(Calendar.SECOND, 0);
                        start.set(Calendar.MILLISECOND, 0);
                        Calendar end = Calendar.getInstance();
                        end.set(Calendar.HOUR_OF_DAY, 23);
                        end.set(Calendar.MINUTE, 59);
                        end.set(Calendar.SECOND, 59);
                        end.set(Calendar.MILLISECOND, 999);
                        paymentRepository.loadLocalReport(start.getTimeInMillis(), end.getTimeInMillis(),
                                userId, new PaymentRepository.ReportCallback() {
                                    @Override
                                    public void onLoaded(
                                            List<PaymentEntity> payments,
                                            List<SaleMovementRow> movements) {
                                        if (isFinishing())
                                            return;
                                        long localPaymentsTotal = 0;
                                        for (PaymentEntity p : payments) {
                                            localPaymentsTotal += p.getAmount();
                                        }
                                        long localMovementsTotal = 0;
                                        for (SaleMovementRow m : movements) {
                                            localMovementsTotal += Math.round(m.unitPrice * m.quantity);
                                        }
                                        long localTotal = Math.max(localPaymentsTotal, localMovementsTotal);
                                        int localCount = Math.max(payments.size(), movements.size());
                                        if (backendReport.grossSales <= 0 && localTotal > 0) {
                                            backendReport.grossSales = localTotal;
                                            backendReport.orderCount = Math.max(backendReport.orderCount, localCount);
                                        } else if (localTotal > backendReport.grossSales) {
                                            backendReport.grossSales = localTotal;
                                            backendReport.orderCount = Math.max(backendReport.orderCount, localCount);
                                        }
                                        showFinancialReport(backendReport, from, to);
                                    }

                                    @Override
                                    public void onError(String message) {
                                        if (!isFinishing()) {
                                            showFinancialReport(backendReport, from, to);
                                        }
                                    }
                                });
                    }

                    @Override
                    public void onFailure(Call<FinancialReportResponse> call, Throwable error) {
                        if (!isFinishing()) {
                            showErrorDialog("No se pudo conectar con el backend.",
                                    error.getLocalizedMessage());
                        }
                    }
                });
    }

    private void loadLocalReport(String from, String to) {
        Calendar start = Calendar.getInstance();
        start.set(Calendar.DAY_OF_MONTH, 1);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        end.set(Calendar.SECOND, 59);
        end.set(Calendar.MILLISECOND, 999);

        paymentRepository.loadLocalReport(start.getTimeInMillis(), end.getTimeInMillis(),
                userId, new PaymentRepository.ReportCallback() {
                    @Override
                    public void onLoaded(
                            List<PaymentEntity> payments,
                            List<SaleMovementRow> movements) {
                        if (isFinishing())
                            return;
                        long total = 0;
                        for (PaymentEntity payment : payments)
                            total += payment.getAmount();
                        if (total == 0 && !movements.isEmpty()) {
                            for (SaleMovementRow movement : movements) {
                                total += Math.round(movement.unitPrice * movement.quantity);
                            }
                        }
                        int count = Math.max(payments.size(), movements.size());
                        showLocalFinancialReport(total, count, movements.size(), from, to);
                    }

                    @Override
                    public void onError(String message) {
                        if (!isFinishing())
                            showErrorDialog("No se pudo cargar el reporte.", message);
                    }
                });
    }

    private void showLocalFinancialReport(
            long total,
            int paymentCount,
            int movementCount,
            String from,
            String to) {
        NumberFormat currencyFormat = getCurrencyFormat();
        long neto = Math.round(total / 1.19d);
        long iva = total - neto;
        String message = "Período: " + from + " al " + to
                + "\n\nTotal con IVA (19%): " + currencyFormat.format(total)
                + "\nNeto / Ganancias: " + currencyFormat.format(neto)
                + "\nIVA (19%): " + currencyFormat.format(iva)
                + "\nPagos confirmados: " + paymentCount
                + "\nMovimientos de salida: " + movementCount
                + "\nOrigen: Room (modo autónomo)";
        new AlertDialog.Builder(this)
                .setTitle("Reportes financieros")
                .setMessage(message)
                .setNegativeButton("Ver / Compartir Último PDF",
                        (dialog, which) -> showLastPdfOptionsDialog())
                .setNeutralButton("Exportar PDF / CSV",
                        (dialog, which) -> showReportExportActionsDialog(from, to, false))
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void exportLocalReport(String from, String to) {
        Calendar start = Calendar.getInstance();
        start.set(Calendar.DAY_OF_MONTH, 1);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        Calendar end = Calendar.getInstance();
        end.set(Calendar.HOUR_OF_DAY, 23);
        end.set(Calendar.MINUTE, 59);
        end.set(Calendar.SECOND, 59);
        end.set(Calendar.MILLISECOND, 999);
        paymentRepository.loadLocalReport(start.getTimeInMillis(), end.getTimeInMillis(),
                userId, new PaymentRepository.ReportCallback() {
                    @Override
                    public void onLoaded(
                            List<PaymentEntity> payments,
                            List<SaleMovementRow> movements) {
                        if (isFinishing())
                            return;
                        StringBuilder csv = new StringBuilder(
                                "tipo,fecha,detalle,cantidad,precio_unitario,total,estado,transaction_id\n");
                        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                        for (PaymentEntity payment : payments) {
                            appendCsvRow(csv, "pago", dateFormat.format(new Date(payment.getCreatedAt())),
                                    payment.getSubject(), "", "", payment.getAmount(),
                                    payment.getStatus(), payment.getTransactionId());
                        }
                        for (SaleMovementRow movement : movements) {
                            double total = movement.unitPrice * movement.quantity;
                            appendCsvRow(csv, "salida", dateFormat.format(new Date(movement.timestamp)),
                                    movement.productName, movement.quantity, movement.unitPrice,
                                    total, "", "");
                        }
                        if (payments.isEmpty() && movements.isEmpty()) {
                            showErrorDialog("Reporte vacío",
                                    "No hay pagos ni movimientos para compartir en este período.");
                            return;
                        }
                        shareCsv(csv.toString(), from, to);
                    }

                    @Override
                    public void onError(String message) {
                        if (!isFinishing())
                            showErrorDialog("No se pudo exportar el reporte.", message);
                    }
                });
    }

    private void appendCsvRow(
            StringBuilder csv,
            String type,
            String date,
            String detail,
            Object quantity,
            Object unitPrice,
            Object total,
            String status,
            String transactionId) {
        csv.append(csvValue(type)).append(',')
                .append(csvValue(date)).append(',')
                .append(csvValue(detail)).append(',')
                .append(csvValue(quantity)).append(',')
                .append(csvValue(unitPrice)).append(',')
                .append(csvValue(total)).append(',')
                .append(csvValue(status)).append(',')
                .append(csvValue(transactionId)).append('\n');
    }

    private String csvValue(Object value) {
        String text = value == null ? "" : value.toString();
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private void showFinancialReport(FinancialReportResponse report, String from, String to) {
        NumberFormat currencyFormat = getCurrencyFormat();
        String paymentStatus = report.orderCount > 0
                ? "Pagos confirmados (PAID)"
                : "Sin pagos confirmados";
        String message = "Período: " + from + " al " + to
                + "\n\nTotal recaudado: " + currencyFormat.format(report.grossSales)
                + "\nPagos / órdenes: " + report.orderCount
                + "\nEstado: " + paymentStatus;

        new AlertDialog.Builder(this)
                .setTitle("Reportes financieros")
                .setMessage(message)
                .setNegativeButton("Ver / Compartir Último PDF",
                        (dialog, which) -> showLastPdfOptionsDialog())
                .setNeutralButton("Exportar PDF / CSV",
                        (dialog, which) -> showReportExportActionsDialog(from, to, true))
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void showReportExportActionsDialog(String from, String to, boolean backendReport) {
        String[] actions = {
                "Generar / abrir PDF",
                "Ver / compartir último PDF",
                "Exportar / compartir CSV"
        };
        new AlertDialog.Builder(this)
                .setTitle("Exportar reporte")
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        generatePdfReport();
                    } else if (which == 1) {
                        showLastPdfOptionsDialog();
                    } else if (backendReport) {
                        exportBackendReport(from, to);
                    } else {
                        exportLocalReport(from, to);
                    }
                })
                .show();
    }

    private void showLastPdfOptionsDialog() {
        String[] actions = { "Abrir PDF", "Compartir PDF" };
        new AlertDialog.Builder(this)
                .setTitle("Último PDF de FerreStock")
                .setItems(actions, (dialog, which) -> loadLastPdf(which == 1))
                .show();
    }

    private void generatePdfReport() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && ContextCompat.checkSelfPermission(this,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            exportPdfAfterPermission = true;
            ActivityCompat.requestPermissions(this,
                    new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE },
                    REQUEST_WRITE_DOWNLOADS);
            return;
        }

        exportPdfAfterPermission = false;
        pdfReportManager.generateOrReuse(new PdfReportManager.Callback() {
            @Override
            public void onReady(Uri uri, boolean reused) {
                runOnUiThread(() -> {
                    if (isFinishing())
                        return;
                    if (reused) {
                        Toast.makeText(MainActivity.this, "Abriendo el PDF existente.",
                                Toast.LENGTH_SHORT).show();
                    }
                    openPdf(uri);
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void loadLastPdf(boolean share) {
        pdfReportManager.loadLastPdf(new PdfReportManager.Callback() {
            @Override
            public void onReady(Uri uri, boolean reused) {
                runOnUiThread(() -> {
                    if (isFinishing())
                        return;
                    if (share) {
                        sharePdf(uri);
                    } else {
                        openPdf(uri);
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void openPdf(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/pdf");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "No hay un visor PDF instalado.", Toast.LENGTH_LONG).show();
        }
    }

    private void sharePdf(Uri uri) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.setClipData(ClipData.newUri(getContentResolver(), "Reporte PDF", uri));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "Compartir reporte PDF"));
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, "No hay aplicaciones disponibles para compartir el PDF.",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_WRITE_DOWNLOADS || !exportPdfAfterPermission)
            return;
        exportPdfAfterPermission = false;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            generatePdfReport();
        } else {
            Toast.makeText(this, "Se necesita permiso de almacenamiento para guardar el PDF.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private NumberFormat getCurrencyFormat() {
        NumberFormat format = NumberFormat.getCurrencyInstance(new Locale("es", "CL"));
        format.setCurrency(Currency.getInstance("CLP"));
        format.setMaximumFractionDigits(0);
        format.setMinimumFractionDigits(0);
        return format;
    }

    private void exportBackendReport(String from, String to) {
        RetrofitClient.getApiService(config.getBackendBaseUrl()).exportReport(from, to)
                .enqueue(new Callback<ResponseBody>() {
                    @Override
                    public void onResponse(
                            Call<ResponseBody> call,
                            Response<ResponseBody> response) {
                        if (isFinishing())
                            return;
                        if (!response.isSuccessful() || response.body() == null) {
                            showApiError("No se pudo exportar el reporte.",
                                    response.code(), response.errorBody());
                            return;
                        }
                        try {
                            String csv = response.body().string();
                            if (csv.trim().isEmpty()) {
                                showErrorDialog("Reporte vacío",
                                        "No hay datos CSV para compartir en este período.");
                                return;
                            }
                            shareCsv(csv, from, to);
                        } catch (IOException error) {
                            showErrorDialog("No se pudo leer el CSV.", error.getMessage());
                        }
                    }

                    @Override
                    public void onFailure(Call<ResponseBody> call, Throwable error) {
                        if (!isFinishing()) {
                            showErrorDialog("No se pudo conectar con el backend.",
                                    error.getLocalizedMessage());
                        }
                    }
                });
    }

    private void shareCsv(String csv, String from, String to) {
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/csv");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT,
                "Reporte financiero " + from + " a " + to + ".csv");
        sendIntent.putExtra(Intent.EXTRA_TEXT, csv);
        try {
            startActivity(Intent.createChooser(sendIntent, "Exportar / Compartir CSV"));
        } catch (ActivityNotFoundException error) {
            showErrorDialog("No hay aplicaciones disponibles para compartir el reporte.",
                    error.getLocalizedMessage());
        }
    }

    private void showApiError(String title, int statusCode, ResponseBody errorBody) {
        String message = "Error HTTP " + statusCode;
        try {
            if (errorBody != null)
                message += "\n" + errorBody.string();
        } catch (IOException error) {
            message += "\nNo se pudo leer el detalle del error.";
        }
        showErrorDialog(title, message);
    }

    private void showErrorDialog(String title, String detail) {
        String message = detail == null || detail.trim().isEmpty()
                ? "Inténtalo nuevamente."
                : detail;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void checkBackendHealth() {
        RetrofitClient.getApiService(config.getBackendBaseUrl()).getHealth()
                .enqueue(new Callback<HealthResponse>() {
                    @Override
                    public void onResponse(
                            Call<HealthResponse> call,
                            Response<HealthResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            Log.i(TAG, "Backend conectado: " + response.body().status);
                            return;
                        }
                        Log.e(TAG, "Error HTTP al conectar con el backend: " + response.code());
                        Toast.makeText(MainActivity.this,
                                "No se pudo conectar con el backend.", Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onFailure(Call<HealthResponse> call, Throwable error) {
                        Log.e(TAG, "Falló la conexión con el backend.", error);
                        Toast.makeText(MainActivity.this,
                                "No se pudo conectar con el backend.", Toast.LENGTH_LONG).show();
                    }
                });
    }
}
