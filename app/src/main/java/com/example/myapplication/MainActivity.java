package com.example.myapplication;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.config.AppConfigManager;
import com.example.myapplication.data.local.entity.PaymentEntity;
import com.example.myapplication.data.local.entity.UserEntity;
import com.example.myapplication.data.repository.AuthRepository;
import com.example.myapplication.network.PaymentRepository;
import com.example.myapplication.network.model.ReportSummaryResponse;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.ui.dashboard.DashboardActivity;
import com.example.myapplication.ui.history.HistoryActivity;
import com.example.myapplication.ui.home.HomeActivity;
import com.example.myapplication.ui.salida.SalidaNuevaActivity;
import com.example.myapplication.util.ChileCurrencyFormatter;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private AuthRepository authRepository;
    private PaymentRepository paymentRepository;
    private AppConfigManager configManager;
    private TextView tvUserGreeting;
    private int currentUserId = -1;
    private String currentFirebaseUid = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        authRepository = new AuthRepository(this);
        configManager = new AppConfigManager(this);
        if (!authRepository.isLoggedIn()) {
            goToLogin();
            return;
        }

        setContentView(R.layout.activity_main);
        tvUserGreeting = findViewById(R.id.tvUserGreeting);
        setupMenuListeners();
        loadUserData();
    }

    private void loadUserData() {
        authRepository.getCurrentUser(resource -> {
            if (resource.isSuccess() && resource.getData() != null) {
                UserEntity user = resource.getData();
                currentUserId = user.getId();
                currentFirebaseUid = user.getFirebaseUid() != null ? user.getFirebaseUid() : "";
                paymentRepository = new PaymentRepository(this, currentUserId, currentFirebaseUid);
                String name = user.getFullName() != null && !user.getFullName().isEmpty()
                        ? user.getFullName()
                        : user.getUsername();
                tvUserGreeting.setText("Hola, " + name + " \uD83D\uDC4B");
            } else if (resource.isError()) {
                goToLogin();
            }
        });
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
            if (!prefs.getBoolean("fix_stock_146_to_78_done", false)) {
                db.productDao().updateStockWhereEquals(146, 78, System.currentTimeMillis());
                db.productDao().updateStockWhereEquals(108, 78, System.currentTimeMillis());
                prefs.edit().putBoolean("fix_stock_146_to_78_done", true).apply();
            }
        });
    }

    private void setupMenuListeners() {
        findViewById(R.id.cardInicio).setOnClickListener(v -> startActivity(new Intent(this, HomeActivity.class)));

        findViewById(R.id.cardSalida)
                .setOnClickListener(v -> startActivity(new Intent(this, SalidaNuevaActivity.class)));

        findViewById(R.id.cardDashboard)
                .setOnClickListener(v -> startActivity(new Intent(this, DashboardActivity.class)));

        findViewById(R.id.cardHistorial)
                .setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));

        findViewById(R.id.cardReportes).setOnClickListener(v -> showReportDialog());

        findViewById(R.id.btnLogout).setOnClickListener(v -> confirmLogout());
    }

    private void showReportDialog() {
        if (paymentRepository == null && currentUserId > 0) {
            paymentRepository = new PaymentRepository(this, currentUserId, currentFirebaseUid);
        }
        if (paymentRepository == null) {
            Toast.makeText(this, "Aún estamos cargando tu sesión.", Toast.LENGTH_SHORT).show();
            return;
        }

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_financial_report, null, false);
        TextView tvSummary = dialogView.findViewById(R.id.tvReportSummary);
        TextView tvBackendInfo = dialogView.findViewById(R.id.tvReportBackendUrl);
        MaterialButton btnOpenReport = dialogView.findViewById(R.id.btnOpenReport);

        String[] range = currentMonthRange();
        String from = range[0];
        String to = range[1];
        tvBackendInfo.setText("Período " + from + " al " + to + "\nBackend activo: "
                + configManager.getBackendBaseUrl());
        tvSummary.setText("Consultando resumen financiero en el servidor...");

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Reportes financieros")
                .setView(dialogView)
                .setNegativeButton("Cerrar", null)
                .create();

        btnOpenReport.setOnClickListener(v -> openReportUrl(from, to));
        dialog.show();
        loadBackendReport(from, to, tvSummary);
    }

    private void loadBackendReport(String from, String to, TextView target) {
        paymentRepository.loadReportSummary(from, to, new PaymentRepository.ReportCallback() {
            @Override
            public void onLoaded(ReportSummaryResponse report) {
                paymentRepository.loadLocalReport(from, to, new PaymentRepository.ReportCallback() {
                    @Override
                    public void onLoaded(ReportSummaryResponse localReport) {
                        if (isFinishing())
                            return;
                        ReportSummaryResponse finalReport = report;
                        if (localReport != null && localReport.ordersCount > 0) {
                            if (finalReport == null || finalReport.ordersCount == 0
                                    || localReport.totalGrossAmount > finalReport.totalGrossAmount) {
                                finalReport = localReport;
                            }
                        }
                        target.setText(formatReport(finalReport));
                    }

                    @Override
                    public void onError(String localError) {
                        if (isFinishing())
                            return;
                        target.setText(formatReport(report));
                    }
                });
            }

            @Override
            public void onError(String message) {
                paymentRepository.loadLocalReport(from, to, new PaymentRepository.ReportCallback() {
                    @Override
                    public void onLoaded(ReportSummaryResponse report) {
                        if (isFinishing())
                            return;
                        target.setText(formatReport(report) + "\n\nNota servidor: " + message);
                    }

                    @Override
                    public void onError(String localError) {
                        if (isFinishing())
                            return;
                        target.setText("No se pudo cargar el reporte: " + message);
                    }
                });
            }
        });
    }

    private String formatReport(ReportSummaryResponse report) {
        if (report == null)
            return "Sin datos disponibles.";
        String base = "Total recaudado: " + ChileCurrencyFormatter.format(report.totalGrossAmount)
                + "\nVentas netas (sin IVA): " + ChileCurrencyFormatter.format(report.netSalesAmount)
                + "\nIVA incluido (19%): " + ChileCurrencyFormatter.format(report.vatAmount)
                + "\nComisión estimada Khipu: " + ChileCurrencyFormatter.format(report.gatewayFeeAmount)
                + "\nIngreso estimado después de comisión: " + ChileCurrencyFormatter.format(report.netAfterFeeAmount)
                + "\nPagos / órdenes: " + report.ordersCount;
        if (report.ordersCount == 0) {
            return base + "\nEstado: Sin pagos confirmados en el período seleccionado.";
        }
        return base;
    }

    private void openReportUrl(String from, String to) {
        String url = configManager.getBackendBaseUrl()
                + "api/reports/export?from=" + from + "&to=" + to;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception error) {
            Toast.makeText(this, "No se pudo abrir el reporte: " + error.getLocalizedMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private String[] currentMonthRange() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar end = Calendar.getInstance();
        Calendar start = Calendar.getInstance();
        start.set(Calendar.DAY_OF_MONTH, 1);
        return new String[] { format.format(start.getTime()), format.format(end.getTime()) };
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
                .setTitle("Cerrar sesión")
                .setMessage("¿Estás seguro de que deseas salir de tu cuenta?")
                .setPositiveButton("Salir", (dialog, which) -> {
                    authRepository.logout();
                    goToLogin();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void goToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
