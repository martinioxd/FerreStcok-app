package com.example.myapplication.util;

/**
 * Clase envoltorio genérica para comunicar el estado de una operación
 * desde el Repositorio hacia el ViewModel y la UI.
 *
 * Representa tres posibles estados:
 * - SUCCESS: La operación completó exitosamente. Puede contener datos.
 * - ERROR:   La operación falló. Contiene un mensaje de error.
 * - LOADING: La operación está en curso (útil para mostrar spinners).
 *
 * Uso en el ViewModel:
 * <pre>
 *   MutableLiveData<Resource<OpenFoodFactsResponse>> result = new MutableLiveData<>();
 *   result.postValue(Resource.loading());
 *   // ... tras la petición:
 *   result.postValue(Resource.success(response));
 *   // ... o en caso de error:
 *   result.postValue(Resource.error("Producto no encontrado", null));
 * </pre>
 *
 * @param <T> Tipo del dato que contiene el resultado en caso de éxito.
 */
public class Resource<T> {

    public enum Status { SUCCESS, ERROR, LOADING }

    private final Status status;
    private final T data;
    private final String message;

    // ─── Constructor Privado ─────────────────────────────────────────────────────
    private Resource(Status status, T data, String message) {
        this.status  = status;
        this.data    = data;
        this.message = message;
    }

    // ─── Fábricas Estáticas ──────────────────────────────────────────────────────

    /** Crea un Resource en estado ÉXITO con datos. */
    public static <T> Resource<T> success(T data) {
        return new Resource<>(Status.SUCCESS, data, null);
    }

    /** Crea un Resource en estado ERROR con mensaje y datos opcionales. */
    public static <T> Resource<T> error(String message, T data) {
        return new Resource<>(Status.ERROR, data, message);
    }

    /** Crea un Resource en estado CARGANDO sin datos. */
    public static <T> Resource<T> loading() {
        return new Resource<>(Status.LOADING, null, null);
    }

    // ─── Getters ─────────────────────────────────────────────────────────────────

    public Status getStatus()  { return status; }
    public T getData()         { return data; }
    public String getMessage() { return message; }

    public boolean isSuccess() { return status == Status.SUCCESS; }
    public boolean isError()   { return status == Status.ERROR; }
    public boolean isLoading() { return status == Status.LOADING; }
}
