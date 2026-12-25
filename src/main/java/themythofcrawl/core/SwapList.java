package themythofcrawl.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.RandomAccess;
import java.util.Spliterator;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * V_16.20: a short list that several threads read while another one changes it: the settings of a project. Whoever goes through it sees it as it was
 * when they began; a change is there all at once or not at all.
 */
public final class SwapList<E> extends java.util.AbstractList<E> implements RandomAccess {
    private volatile List<E> now = List.of();

    private List<E> copy() {
        return new ArrayList<>(now);
    }

    /** These instead of those that are in it. */
    public synchronized void swap(Collection<? extends E> all) {
        now = Collections.unmodifiableList(new ArrayList<>(all));
    }

    @Override
    public E get(int i) {
        return now.get(i);
    }

    @Override
    public int size() {
        return now.size();
    }

    @Override
    public synchronized E set(int i, E e) {
        List<E> l = copy();
        E was = l.set(i, e);
        swap(l);
        return was;
    }

    @Override
    public synchronized boolean add(E e) {
        List<E> l = copy();
        l.add(e);
        swap(l);
        return true;
    }

    @Override
    public synchronized void add(int i, E e) {
        List<E> l = copy();
        l.add(i, e);
        swap(l);
    }

    @Override
    public synchronized boolean addAll(Collection<? extends E> c) {
        List<E> l = copy();
        boolean more = l.addAll(c);
        swap(l);
        return more;
    }

    @Override
    public synchronized E remove(int i) {
        List<E> l = copy();
        E was = l.remove(i);
        swap(l);
        return was;
    }

    @Override
    public synchronized boolean remove(Object o) {
        List<E> l = copy();
        boolean was = l.remove(o);
        swap(l);
        return was;
    }

    @Override
    public synchronized boolean removeIf(Predicate<? super E> p) {
        List<E> l = copy();
        boolean was = l.removeIf(p);
        swap(l);
        return was;
    }

    @Override
    public synchronized boolean removeAll(Collection<?> c) {
        return removeIf(c::contains);
    }

    @Override
    public synchronized boolean retainAll(Collection<?> c) {
        return removeIf(e -> !c.contains(e));
    }

    @Override
    public synchronized void replaceAll(UnaryOperator<E> op) {
        List<E> l = copy();
        l.replaceAll(op);
        swap(l);
    }

    @Override
    public synchronized void sort(Comparator<? super E> c) {
        List<E> l = copy();
        l.sort(c);
        swap(l);
    }

    @Override
    public void clear() {
        swap(List.of());
    }

    @Override
    public Iterator<E> iterator() {
        return now.iterator();
    }

    @Override
    public ListIterator<E> listIterator() {
        return now.listIterator();
    }

    @Override
    public ListIterator<E> listIterator(int i) {
        return now.listIterator(i);
    }

    @Override
    public List<E> subList(int from, int to) {
        return now.subList(from, to);
    }

    @Override
    public Spliterator<E> spliterator() {
        return now.spliterator();
    }

    @Override
    public Object[] toArray() {
        return now.toArray();
    }

    @Override
    public <T> T[] toArray(T[] a) {
        return now.toArray(a);
    }
}
