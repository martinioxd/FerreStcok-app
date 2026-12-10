package com.example.myapplication.ui.form;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;

import com.example.myapplication.data.local.entity.ProductEntity;
import com.example.myapplication.data.remote.model.OpenFoodFactsResponse;
import com.example.myapplication.data.repository.InventoryRepository;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;

public class FormViewModel extends AndroidViewModel {

    private final InventoryRepository repository;

    private boolean isEditMode = false;

    private ProductEntity productToEdit = null;

    private final MutableLiveData<Resource<OpenFoodFactsResponse>> apiFetchResult
            = new MutableLiveData<>();

    private final MutableLiveData<Resource<Long>> saveResult = new MutableLiveData<>();

    private final MutableLiveData<String> selectedImageUrl = new MutableLiveData<>();

    private final MutableLiveData<String> scannedBarcode = new MutableLiveData<>();

    public FormViewModel(@NonNull Application application) {
        super(application);
        SessionManager session = SessionManager.getInstance(application);
        repository = InventoryRepository.getInstance(
            application,
            session.getUserId(),
            session.getFirebaseUid()
        );
    }

    public void initEditMode(ProductEntity product) {
        this.isEditMode     = true;
        this.productToEdit  = product;
        if (product.getImageUrl() != null) {
            selectedImageUrl.setValue(product.getImageUrl());
        }
        if (product.getBarcode() != null) {
            scannedBarcode.setValue(product.getBarcode());
        }
    }

    public void onBarcodeScanned(String barcode, String category) {
        if (barcode == null || barcode.trim().isEmpty()) return;
        scannedBarcode.setValue(barcode.trim());
        fetchProductFromApi(barcode.trim(), category);
    }

    public void fetchProductFromApi(String barcode, String category) {
        Resource<?> current = apiFetchResult.getValue();
        if (current != null && current.isLoading()) return;

        LiveData<Resource<OpenFoodFactsResponse>> repoLiveData =
                repository.fetchProductByBarcode(barcode, category);

        Observer<Resource<OpenFoodFactsResponse>> observer = new Observer<Resource<OpenFoodFactsResponse>>() {
            @Override
            public void onChanged(Resource<OpenFoodFactsResponse> result) {
                apiFetchResult.postValue(result);
                if (result != null && !result.isLoading()) {
                    repoLiveData.removeObserver(this);
                }
            }
        };
        repoLiveData.observeForever(observer);
    }

    public void setImageUrl(String imageUrl) {
        selectedImageUrl.setValue(imageUrl);
    }

    public void setImageFromGallery(Uri uri) {
        if (uri != null) {
            selectedImageUrl.setValue(uri.toString());
        }
    }

    // Guardan datos
    public void saveProduct(
            String name,
            String category,
            String location,
            double price,
            int stock,
            boolean isBulk
    ) {
        Resource<?> current = saveResult.getValue();
        if (current != null && current.isLoading()) return;

        saveResult.setValue(Resource.loading());

        ProductEntity product;

        if (isEditMode && productToEdit != null) {
            product = productToEdit;
            product.setName(name);
            product.setCategory(category);
            product.setLocation(location);
            product.setPrice(price);
            product.setStock(stock);
            product.setBulk(isBulk);

            String imageUrl = selectedImageUrl.getValue();
            if (imageUrl != null) {
                product.setImageUrl(imageUrl);
            }

            String barcode = scannedBarcode.getValue();
            if (barcode != null) {
                product.setBarcode(barcode);
            }

            repository.updateProduct(product);
            saveResult.postValue(Resource.success((long) product.getId()));

        } else {
            product = new ProductEntity();
            product.setName(name);
            product.setCategory(category);
            product.setLocation(location);
            product.setPrice(price);
            product.setStock(stock);
            product.setBulk(isBulk);
            product.setImageUrl(selectedImageUrl.getValue());
            product.setBarcode(scannedBarcode.getValue());

            repository.insertProduct(product).observeForever(newId -> {
                if (newId != null && newId > 0) {
                    saveResult.postValue(Resource.success(newId));
                } else {
                    saveResult.postValue(Resource.error("Error al guardar el producto", null));
                }
            });
        }
    }

    // Consultan datos
    public LiveData<Resource<OpenFoodFactsResponse>> getApiFetchResult() {
        return apiFetchResult;
    }

    public LiveData<Resource<Long>> getSaveResult() {
        return saveResult;
    }

    public LiveData<String> getSelectedImageUrl() {
        return selectedImageUrl;
    }

    public LiveData<String> getScannedBarcode() {
        return scannedBarcode;
    }

    public LiveData<ProductEntity> getProductById(int productId) {
        return repository.getProductById(productId);
    }

    public boolean isEditMode() { return isEditMode; }

    public ProductEntity getProductToEdit() { return productToEdit; }
}
