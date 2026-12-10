package com.example.myapplication.ui.history;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.MovementEntity;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Adapter para el RecyclerView de la pantalla de Historial de Movimientos.
 */
public class MovementAdapter extends ListAdapter<MovementEntity, MovementAdapter.MovementViewHolder> {

    public interface OnMovementClickListener {
        void onMovementClicked(MovementEntity movement);
    }

    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("dd MMM yyyy · HH:mm", new Locale("es", "ES"));
    private final OnMovementClickListener clickListener;

    public MovementAdapter() {
        this(null);
    }

    public MovementAdapter(OnMovementClickListener clickListener) {
        super(DIFF_CALLBACK);
        this.clickListener = clickListener;
    }

    private static final DiffUtil.ItemCallback<MovementEntity> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<MovementEntity>() {
                @Override
                public boolean areItemsTheSame(@NonNull MovementEntity oldItem, @NonNull MovementEntity newItem) {
                    return oldItem.getId() == newItem.getId();
                }

                @Override
                public boolean areContentsTheSame(@NonNull MovementEntity oldItem, @NonNull MovementEntity newItem) {
                    return oldItem.getProductId() == newItem.getProductId()
                            && oldItem.getQuantity() == newItem.getQuantity()
                            && oldItem.getTimestamp() == newItem.getTimestamp()
                            && oldItem.getMovementType().equals(newItem.getMovementType())
                            && oldItem.isCancelled() == newItem.isCancelled()
                            && equal(oldItem.getCancelReason(), newItem.getCancelReason())
                            && oldItem.getCancelledAt() == newItem.getCancelledAt();
                }

                private boolean equal(String left, String right) {
                    return left == null ? right == null : left.equals(right);
                }
            };

    @NonNull
    @Override
    public MovementViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_movement, parent, false);
        return new MovementViewHolder(view, clickListener);
    }

    @Override
    public void onBindViewHolder(@NonNull MovementViewHolder holder, int position) {
        MovementEntity movement = getItem(position);
        holder.bind(movement, dateFormat);
    }

    public static class MovementViewHolder extends RecyclerView.ViewHolder {

        private final View viewTypeIndicator;
        private final TextView tvMovementTypeBadge;
        private final TextView tvMovementProductName;
        private final TextView tvMovementDate;
        private final TextView tvMovementUser;
        private final TextView tvMovementStockChange;
        private final TextView tvMovementNotes;
        private final TextView tvMovementQuantity;
        private final OnMovementClickListener clickListener;
        private MovementEntity boundMovement;

        public MovementViewHolder(
                @NonNull View itemView,
                OnMovementClickListener clickListener
        ) {
            super(itemView);
            this.clickListener = clickListener;
            viewTypeIndicator = itemView.findViewById(R.id.view_type_indicator);
            tvMovementTypeBadge = itemView.findViewById(R.id.tv_movement_type_badge);
            tvMovementProductName = itemView.findViewById(R.id.tv_movement_product_name);
            tvMovementDate = itemView.findViewById(R.id.tv_movement_date);
            tvMovementUser = itemView.findViewById(R.id.tv_movement_user);
            tvMovementStockChange = itemView.findViewById(R.id.tv_movement_stock_change);
            tvMovementNotes = itemView.findViewById(R.id.tv_movement_notes);
            tvMovementQuantity = itemView.findViewById(R.id.tv_movement_quantity);
            itemView.setOnClickListener(view -> {
                if (clickListener != null && boundMovement != null) {
                    clickListener.onMovementClicked(boundMovement);
                }
            });
        }

        public void bind(MovementEntity movement, SimpleDateFormat dateFormat) {
            boundMovement = movement;
            Context context = itemView.getContext();

            // Nombre del producto
            tvMovementProductName.setText(movement.getProductName());

            // Fecha y usuario
            tvMovementDate.setText(dateFormat.format(new Date(movement.getTimestamp())));
            tvMovementUser.setText(movement.getUser() != null ? movement.getUser() : "Admin");

            // Cambio de stock
            tvMovementStockChange.setText(String.format(
                    context.getString(R.string.movement_stock_format),
                    movement.getStockBefore(),
                    movement.getStockAfter()
            ));

            // Notas
            String notes = movement.getNotes() == null ? "" : movement.getNotes().trim();
            if (movement.isCancelled()) {
                String cancellationDate = movement.getCancelledAt() > 0
                        ? dateFormat.format(new Date(movement.getCancelledAt())) : "";
                String cancellationReason = movement.getCancelReason() == null
                        || movement.getCancelReason().trim().isEmpty()
                        ? "Sin motivo" : movement.getCancelReason().trim();
                String cancellationNote = "Anulada: " + cancellationReason
                        + " · stock repuesto " + cancellationDate;
                notes = notes.isEmpty()
                        ? cancellationNote
                        : cancellationNote + "\nNota original: " + notes;
            }
            if (!notes.isEmpty()) {
                tvMovementNotes.setVisibility(View.VISIBLE);
                tvMovementNotes.setText("Obs: " + notes);
            } else {
                tvMovementNotes.setVisibility(View.GONE);
            }

            // Tipo de movimiento y colores
            String type = movement.getMovementType();
            tvMovementTypeBadge.setText(movement.isCancelled() ? "ANULADA" : type);

            int colorIndicator;
            int colorBadgeBg;
            String quantityText;

            switch (type) {
                case MovementEntity.TYPE_ENTRADA:
                    colorIndicator = ContextCompat.getColor(context, R.color.color_entrada);
                    colorBadgeBg = ContextCompat.getColor(context, R.color.color_entrada_bg);
                    quantityText = "+" + movement.getQuantity();
                    break;
                case MovementEntity.TYPE_SALIDA:
                    colorIndicator = ContextCompat.getColor(context, R.color.color_salida);
                    colorBadgeBg = ContextCompat.getColor(context, R.color.color_salida_bg);
                    quantityText = "-" + movement.getQuantity();
                    break;
                case MovementEntity.TYPE_MERMA:
                default:
                    colorIndicator = ContextCompat.getColor(context, R.color.color_merma);
                    colorBadgeBg = ContextCompat.getColor(context, R.color.color_merma_bg);
                    quantityText = "-" + movement.getQuantity();
                    break;
            }

            if (movement.isCancelled()) {
                colorIndicator = ContextCompat.getColor(context, R.color.md_on_surface_variant);
                colorBadgeBg = ContextCompat.getColor(context, R.color.md_outline);
                quantityText = "ANULADA";
                tvMovementQuantity.setTextSize(11);
            } else {
                tvMovementQuantity.setTextSize(18);
            }

            // Aplicar colores
            viewTypeIndicator.setBackgroundColor(colorIndicator);
            tvMovementTypeBadge.setTextColor(colorIndicator);

            if (tvMovementTypeBadge.getBackground() instanceof GradientDrawable) {
                GradientDrawable badgeBg = (GradientDrawable) tvMovementTypeBadge.getBackground().mutate();
                badgeBg.setColor(colorBadgeBg);
            }

            tvMovementQuantity.setText(quantityText);
            tvMovementQuantity.setTextColor(colorIndicator);
        }
    }
}
