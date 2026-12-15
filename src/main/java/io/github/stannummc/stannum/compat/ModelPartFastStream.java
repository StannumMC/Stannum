package io.github.stannummc.stannum.compat;

import net.minecraft.client.model.geom.ModelPart;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import java.util.stream.Collector;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * Provides a zero-allocation repeatable {@link Stream} view over a {@link ModelPart}'s flattened hierarchy
 * specifically for hot {@code root().getAllParts().forEach(ModelPart::resetPose)} calls in {@code HierarchicalModel}
 * and emissive layers, without touching {@link ModelPart#m_171331_()} (preserving 100% compatibility with
 * Embeddium's {@code ModelPartMixin} and Entity Model Features).
 */
public interface ModelPartFastStream {
    boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.fastModelPartReset", "true"));

    ModelPart[] stannum$getPartsArray();

    Stream<ModelPart> stannum$getReusableStream();

    static Stream<ModelPart> reusableStream(ModelPart part) {
        if (part == null) {
            return Stream.empty();
        }
        if (ENABLED && (Object) part instanceof ModelPartFastStream fast) {
            return fast.stannum$getReusableStream();
        }
        return part.m_171331_();
    }

    static ModelPart[] partsArray(ModelPart part) {
        if (part == null) {
            return new ModelPart[0];
        }
        if (ENABLED && (Object) part instanceof ModelPartFastStream fast) {
            return fast.stannum$getPartsArray();
        }
        return part.m_171331_().toArray(ModelPart[]::new);
    }

    final class ArrayBackedReusableStream implements Stream<ModelPart> {
        private final ModelPart[] parts;

        public ArrayBackedReusableStream(ModelPart[] parts) {
            this.parts = parts;
        }

        @Override
        public void forEach(Consumer<? super ModelPart> action) {
            ModelPart[] arr = this.parts;
            for (int i = 0, len = arr.length; i < len; i++) {
                action.accept(arr[i]);
            }
        }

        @Override
        public void forEachOrdered(Consumer<? super ModelPart> action) {
            forEach(action);
        }

        private Stream<ModelPart> delegate() {
            return Arrays.stream(this.parts);
        }

        @Override public Stream<ModelPart> filter(Predicate<? super ModelPart> predicate) { return delegate().filter(predicate); }
        @Override public <R> Stream<R> map(Function<? super ModelPart, ? extends R> mapper) { return delegate().map(mapper); }
        @Override public IntStream mapToInt(ToIntFunction<? super ModelPart> mapper) { return delegate().mapToInt(mapper); }
        @Override public LongStream mapToLong(ToLongFunction<? super ModelPart> mapper) { return delegate().mapToLong(mapper); }
        @Override public DoubleStream mapToDouble(ToDoubleFunction<? super ModelPart> mapper) { return delegate().mapToDouble(mapper); }
        @Override public <R> Stream<R> flatMap(Function<? super ModelPart, ? extends Stream<? extends R>> mapper) { return delegate().flatMap(mapper); }
        @Override public IntStream flatMapToInt(Function<? super ModelPart, ? extends IntStream> mapper) { return delegate().flatMapToInt(mapper); }
        @Override public LongStream flatMapToLong(Function<? super ModelPart, ? extends LongStream> mapper) { return delegate().flatMapToLong(mapper); }
        @Override public DoubleStream flatMapToDouble(Function<? super ModelPart, ? extends DoubleStream> mapper) { return delegate().flatMapToDouble(mapper); }
        @Override public Stream<ModelPart> distinct() { return delegate().distinct(); }
        @Override public Stream<ModelPart> sorted() { return delegate().sorted(); }
        @Override public Stream<ModelPart> sorted(Comparator<? super ModelPart> comparator) { return delegate().sorted(comparator); }
        @Override public Stream<ModelPart> peek(Consumer<? super ModelPart> action) { return delegate().peek(action); }
        @Override public Stream<ModelPart> limit(long maxSize) { return delegate().limit(maxSize); }
        @Override public Stream<ModelPart> skip(long n) { return delegate().skip(n); }
        @Override public Object[] toArray() { return Arrays.copyOf(this.parts, this.parts.length, Object[].class); }
        @Override public <A> A[] toArray(IntFunction<A[]> generator) { return delegate().toArray(generator); }
        @Override public ModelPart reduce(ModelPart identity, BinaryOperator<ModelPart> accumulator) { return delegate().reduce(identity, accumulator); }
        @Override public Optional<ModelPart> reduce(BinaryOperator<ModelPart> accumulator) { return delegate().reduce(accumulator); }
        @Override public <U> U reduce(U identity, BiFunction<U, ? super ModelPart, U> accumulator, BinaryOperator<U> combiner) { return delegate().reduce(identity, accumulator, combiner); }
        @Override public <R> R collect(Supplier<R> supplier, BiConsumer<R, ? super ModelPart> accumulator, BiConsumer<R, R> combiner) { return delegate().collect(supplier, accumulator, combiner); }
        @Override public <R, A> R collect(Collector<? super ModelPart, A, R> collector) { return delegate().collect(collector); }
        @Override public Optional<ModelPart> min(Comparator<? super ModelPart> comparator) { return delegate().min(comparator); }
        @Override public Optional<ModelPart> max(Comparator<? super ModelPart> comparator) { return delegate().max(comparator); }
        @Override public long count() { return this.parts.length; }
        @Override public boolean anyMatch(Predicate<? super ModelPart> predicate) { return delegate().anyMatch(predicate); }
        @Override public boolean allMatch(Predicate<? super ModelPart> predicate) { return delegate().allMatch(predicate); }
        @Override public boolean noneMatch(Predicate<? super ModelPart> predicate) { return delegate().noneMatch(predicate); }
        @Override public Optional<ModelPart> findFirst() { return this.parts.length == 0 ? Optional.empty() : Optional.of(this.parts[0]); }
        @Override public Optional<ModelPart> findAny() { return findFirst(); }
        @Override public Iterator<ModelPart> iterator() { return Spliterators.iterator(spliterator()); }
        @Override public Spliterator<ModelPart> spliterator() { return Spliterators.spliterator(this.parts, Spliterator.ORDERED | Spliterator.IMMUTABLE | Spliterator.NONNULL); }
        @Override public boolean isParallel() { return false; }
        @Override public Stream<ModelPart> sequential() { return this; }
        @Override public Stream<ModelPart> parallel() { return delegate().parallel(); }
        @Override public Stream<ModelPart> unordered() { return this; }
        @Override public Stream<ModelPart> onClose(Runnable closeHandler) { return delegate().onClose(closeHandler); }
        @Override public void close() {}
    }
}
