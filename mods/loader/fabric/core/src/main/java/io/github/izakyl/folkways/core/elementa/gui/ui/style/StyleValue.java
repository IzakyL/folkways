package io.github.izakyl.folkways.core.elementa.gui.ui.style;

public abstract class StyleValue<T> {
    private final String value;
    private T cached;

    public StyleValue(String value) {
        this.value = value;
    }

    protected abstract T doCompute(String value);

    public T get() {
        if (cached == null) {
            cached = doCompute(value);
        }
        return cached;
    }

    static StyleValue<Object> constant(Object result) {
        return new StyleValue<>(result.toString()) {
            @Override
            protected Object doCompute(String ignored) {
                return result;
            }
        };
    }
}
