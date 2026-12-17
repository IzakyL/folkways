package io.github.izakyl.folkways.core.forge.net;

import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Typed play-packet codecs over Forge's FriendlyByteBuf. Field order is the wire order. */
public record StreamCodec<B, T>(BiConsumer<B, T> encoder, Function<B, T> decoder) {
    public static <B, T> StreamCodec<B, T> of(BiConsumer<B, T> encoder, Function<B, T> decoder) {
        return new StreamCodec<>(encoder, decoder);
    }

    public static <B, T> StreamCodec<B, T> ofMember(BiConsumer<T, B> encoder, Function<B, T> decoder) {
        return of((buffer, value) -> encoder.accept(value, buffer), decoder);
    }

    public void encode(B buffer, T value) {
        encoder.accept(buffer, value);
    }

    public T decode(B buffer) {
        return decoder.apply(buffer);
    }

    public <V> StreamCodec<B, V> map(Function<T, V> read, Function<V, T> write) {
        return of((buffer, value) -> encode(buffer, write.apply(value)), buffer -> read.apply(decode(buffer)));
    }

    public <V> StreamCodec<B, V> apply(Function<StreamCodec<B, T>, StreamCodec<B, V>> adapter) {
        return adapter.apply(this);
    }

    public static <B, A, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            Function<A, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer)));
    }

    public static <B, A, C, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            StreamCodec<? super B, C> c, Function<T, C> getC,
            BiFunction<A, C, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
            c.encode(buffer, getC.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer), c.decode(buffer)));
    }

    public interface Factory3<A, C, D, T> {
        T apply(A a, C c, D d);
    }

    public static <B, A, C, D, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            StreamCodec<? super B, C> c, Function<T, C> getC,
            StreamCodec<? super B, D> d, Function<T, D> getD,
            Factory3<A, C, D, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
            c.encode(buffer, getC.apply(value));
            d.encode(buffer, getD.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer), c.decode(buffer), d.decode(buffer)));
    }

    public interface Factory4<A, C, D, E, T> {
        T apply(A a, C c, D d, E e);
    }

    public static <B, A, C, D, E, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            StreamCodec<? super B, C> c, Function<T, C> getC,
            StreamCodec<? super B, D> d, Function<T, D> getD,
            StreamCodec<? super B, E> e, Function<T, E> getE,
            Factory4<A, C, D, E, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
            c.encode(buffer, getC.apply(value));
            d.encode(buffer, getD.apply(value));
            e.encode(buffer, getE.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer), c.decode(buffer), d.decode(buffer), e.decode(buffer)));
    }

    public interface Factory5<A, C, D, E, F, T> {
        T apply(A a, C c, D d, E e, F f);
    }

    public static <B, A, C, D, E, F, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            StreamCodec<? super B, C> c, Function<T, C> getC,
            StreamCodec<? super B, D> d, Function<T, D> getD,
            StreamCodec<? super B, E> e, Function<T, E> getE,
            StreamCodec<? super B, F> f, Function<T, F> getF,
            Factory5<A, C, D, E, F, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
            c.encode(buffer, getC.apply(value));
            d.encode(buffer, getD.apply(value));
            e.encode(buffer, getE.apply(value));
            f.encode(buffer, getF.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer), c.decode(buffer), d.decode(buffer), e.decode(buffer), f.decode(buffer)));
    }

    public interface Factory6<A, C, D, E, F, G, T> {
        T apply(A a, C c, D d, E e, F f, G g);
    }

    public static <B, A, C, D, E, F, G, T> StreamCodec<B, T> composite(
            StreamCodec<? super B, A> a, Function<T, A> getA,
            StreamCodec<? super B, C> c, Function<T, C> getC,
            StreamCodec<? super B, D> d, Function<T, D> getD,
            StreamCodec<? super B, E> e, Function<T, E> getE,
            StreamCodec<? super B, F> f, Function<T, F> getF,
            StreamCodec<? super B, G> g, Function<T, G> getG,
            Factory6<A, C, D, E, F, G, T> create) {
        return of((buffer, value) -> {
            a.encode(buffer, getA.apply(value));
            c.encode(buffer, getC.apply(value));
            d.encode(buffer, getD.apply(value));
            e.encode(buffer, getE.apply(value));
            f.encode(buffer, getF.apply(value));
            g.encode(buffer, getG.apply(value));
        }, buffer -> create.apply(
            a.decode(buffer), c.decode(buffer), d.decode(buffer), e.decode(buffer), f.decode(buffer), g.decode(buffer)));
    }
}
