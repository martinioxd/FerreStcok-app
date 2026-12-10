package com.example.myapplication.ui.salida;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.myapplication.R;
import com.example.myapplication.data.local.entity.ProductEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter para el AutoCompleteTextView de búsqueda de productos.
 * Filtra por nombre o categoría y devuelve el objeto ProductEntity
 * al seleccionar, para que la Activity pueda mostrar los detalles.
 */
public class ProductAutoCompleteAdapter
        extends ArrayAdapter<ProductEntity>
        implements Filterable {

    private final List<ProductEntity> allProducts;
    private List<ProductEntity> filteredProducts;
    private final LayoutInflater inflater;

    public ProductAutoCompleteAdapter(@NonNull Context context,
                                      @NonNull List<ProductEntity> products) {
        super(context, R.layout.spinner_dropdown_item, products);
        this.allProducts      = new ArrayList<>(products);
        this.filteredProducts = new ArrayList<>(products);
        this.inflater         = LayoutInflater.from(context);
    }

    @Override
    public int getCount() {
        return filteredProducts.size();
    }

    @Override
    public ProductEntity getItem(int position) {
        return filteredProducts.get(position);
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.spinner_dropdown_item, parent, false);
        }
        ProductEntity product = filteredProducts.get(position);
        TextView tv = convertView.findViewById(android.R.id.text1);
        if (tv == null) {
            tv = (TextView) convertView;
        }
        tv.setText(product.getName() + " — " + product.getStock() + " uds");
        return convertView;
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                List<ProductEntity> suggestions = new ArrayList<>();

                if (constraint == null || constraint.length() == 0) {
                    suggestions.addAll(allProducts);
                } else {
                    String query = constraint.toString().toLowerCase().trim();
                    for (ProductEntity p : allProducts) {
                        boolean matchName     = p.getName() != null
                                && p.getName().toLowerCase().contains(query);
                        boolean matchCategory = p.getCategory() != null
                                && p.getCategory().toLowerCase().contains(query);
                        boolean matchLocation = p.getLocation() != null
                                && p.getLocation().toLowerCase().contains(query);
                        if (matchName || matchCategory || matchLocation) {
                            suggestions.add(p);
                        }
                    }
                }

                results.values = suggestions;
                results.count  = suggestions.size();
                return results;
            }

            @SuppressWarnings("unchecked")
            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                filteredProducts.clear();
                if (results.values != null) {
                    filteredProducts.addAll((List<ProductEntity>) results.values);
                }
                notifyDataSetChanged();
            }

            @Override
            public CharSequence convertResultToString(Object resultValue) {
                if (resultValue instanceof ProductEntity) {
                    return ((ProductEntity) resultValue).getName();
                }
                return super.convertResultToString(resultValue);
            }
        };
    }
}
