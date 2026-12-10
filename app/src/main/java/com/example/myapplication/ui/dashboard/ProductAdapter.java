package com.example.myapplication.ui.dashboard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.ProductEntity;
import com.google.android.material.card.MaterialCardView;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Adapter para la lista de productos del Dashboard.
 * Utiliza ListAdapter con DiffUtil para actualizaciones eficientes de la UI.
 */
public class ProductAdapter extends ListAdapter<ProductEntity, ProductAdapter.ProductViewHolder> {

    public interface OnProductClickListener {
        void onProductClick(ProductEntity product);
        void onProductLongClick(ProductEntity product);
    }

    private final OnProductClickListener listener;
    private final NumberFormat currencyFormatter;

    public ProductAdapter(OnProductClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
        this.currencyFormatter = NumberFormat.getCurrencyInstance(new Locale("es", "CL"));
        this.currencyFormatter.setMaximumFractionDigits(0);
    }

    private static final DiffUtil.ItemCallback<ProductEntity> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<ProductEntity>() {
                @Override
                public boolean areItemsTheSame(@NonNull ProductEntity oldItem, @NonNull ProductEntity newItem) {
                    return oldItem.getId() == newItem.getId();
                }

                @Override
                public boolean areContentsTheSame(@NonNull ProductEntity oldItem, @NonNull ProductEntity newItem) {
                    return oldItem.getName().equals(newItem.getName())
                            && oldItem.getStock() == newItem.getStock()
                            && Double.compare(oldItem.getPrice(), newItem.getPrice()) == 0
                            && (oldItem.getLocation() != null && oldItem.getLocation().equals(newItem.getLocation()))
                            && (oldItem.getImageUrl() != null && oldItem.getImageUrl().equals(newItem.getImageUrl()))
                            && (oldItem.getCategory() != null && oldItem.getCategory().equals(newItem.getCategory()));
                }
            };

    @NonNull
    @Override
    public ProductViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_product_card, parent, false);
        return new ProductViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ProductViewHolder holder, int position) {
        ProductEntity product = getItem(position);
        holder.bind(product, listener, currencyFormatter);
    }

    public static class ProductViewHolder extends RecyclerView.ViewHolder {

        private final MaterialCardView cardProduct;
        private final ImageView imgProduct;
        private final TextView tvProductName;
        private final TextView tvCategoryBadge;
        private final TextView tvLocation;
        private final TextView tvPrice;
        private final TextView badgeStock;

        public ProductViewHolder(@NonNull View itemView) {
            super(itemView);
            cardProduct = itemView.findViewById(R.id.card_product);
            imgProduct = itemView.findViewById(R.id.img_product);
            tvProductName = itemView.findViewById(R.id.tv_product_name);
            tvCategoryBadge = itemView.findViewById(R.id.tv_category_badge);
            tvLocation = itemView.findViewById(R.id.tv_location);
            tvPrice = itemView.findViewById(R.id.tv_price);
            badgeStock = itemView.findViewById(R.id.badge_stock);
        }

        public void bind(
                ProductEntity product,
                OnProductClickListener listener,
                NumberFormat currencyFormatter
        ) {
            Context context = itemView.getContext();

            // Nombre
            tvProductName.setText(product.getName());

            // Categoría
            if (product.getCategory() != null && !product.getCategory().isEmpty()) {
                tvCategoryBadge.setVisibility(View.VISIBLE);
                tvCategoryBadge.setText(product.getCategory());
            } else {
                tvCategoryBadge.setVisibility(View.GONE);
            }

            // Ubicación
            if (product.getLocation() != null && !product.getLocation().isEmpty()) {
                tvLocation.setVisibility(View.VISIBLE);
                tvLocation.setText(product.getLocation());
            } else {
                tvLocation.setVisibility(View.GONE);
            }

            // Precio
            tvPrice.setText(currencyFormatter.format(product.getPrice()));

            // Stock badge y colores según nivel crítico
            int stock = product.getStock();
            String unitLabel = product.isBulk() ? " bultos" : " uds";
            badgeStock.setText(String.valueOf(stock));

            GradientDrawable background = (GradientDrawable) badgeStock.getBackground().mutate();
            if (product.isLowStock()) {
                badgeStock.setTextColor(ContextCompat.getColor(context, R.color.stock_warning));
                background.setColor(ContextCompat.getColor(context, R.color.stock_warning_bg));
                background.setStroke(2, ContextCompat.getColor(context, R.color.stock_warning));
            } else {
                badgeStock.setTextColor(ContextCompat.getColor(context, R.color.stock_ok));
                background.setColor(ContextCompat.getColor(context, R.color.stock_ok_bg));
                background.setStroke(2, ContextCompat.getColor(context, R.color.stock_ok));
            }

            // Imagen con Glide
            if (product.getImageUrl() != null && !product.getImageUrl().trim().isEmpty()) {
                Glide.with(context)
                        .load(product.getImageUrl())
                        .placeholder(android.R.drawable.ic_menu_gallery)
                        .error(android.R.drawable.ic_menu_gallery)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .fitCenter()
                        .into(imgProduct);
            } else {
                imgProduct.setImageResource(android.R.drawable.ic_menu_gallery);
            }

            // Listeners de interacción
            cardProduct.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onProductClick(product);
                }
            });

            cardProduct.setOnLongClickListener(v -> {
                if (listener != null) {
                    listener.onProductLongClick(product);
                    return true;
                }
                return false;
            });
        }
    }
}
