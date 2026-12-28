package io.github.izakyl.folkways.core.base.net;

public interface PlayCodec<B, T> {
    void encode(B buffer, T value);

    T decode(B buffer);
}
