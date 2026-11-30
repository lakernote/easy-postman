package com.laker.postman.performance.execution;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 并发集合，记录每个元素由哪个线程加入，便于只取消某个线程组持有的连接。
 */
final class ThreadOwnedSet<T> extends AbstractSet<T> {
    private final ConcurrentHashMap<T, Thread> owners = new ConcurrentHashMap<>();

    @Override
    public boolean add(T item) {
        return owners.putIfAbsent(item, Thread.currentThread()) == null;
    }

    @Override
    public boolean remove(Object item) {
        return owners.remove(item) != null;
    }

    @Override
    public boolean contains(Object item) {
        return owners.containsKey(item);
    }

    @Override
    public Iterator<T> iterator() {
        return owners.keySet().iterator();
    }

    @Override
    public int size() {
        return owners.size();
    }

    List<T> ownedBy(Collection<Thread> threads) {
        Set<Thread> lookup = threads instanceof Set<Thread> set ? set : new HashSet<>(threads);
        return owners.entrySet().stream()
                .filter(entry -> lookup.contains(entry.getValue()))
                .map(java.util.Map.Entry::getKey)
                .toList();
    }
}
