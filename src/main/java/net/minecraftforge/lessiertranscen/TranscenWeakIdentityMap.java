package net.minecraftforge.lessiertranscen;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lock-free-read, ReentrantLock-free weak-identity {@link ConcurrentMap} backed by JDK
 * {@link ConcurrentHashMap}. Avoids Guava {@code MapMakerInternalMap$Segment} ({@code ReentrantLock})
 * deadlocks when foreign agents/redefinitions interact with lock segments or read-path cleanup.
 */
public final class TranscenWeakIdentityMap<K, V> implements ConcurrentMap<K, V> {
    private static final int EXPUNGE_BATCH = 32;
    private static final int EXPUNGE_MASK = 63;

    private final ConcurrentHashMap<Object, V> backing = new ConcurrentHashMap<>();
    private final ReferenceQueue<Object> queue = new ReferenceQueue<>();
    private final AtomicInteger writeOps = new AtomicInteger();

    private static final ThreadLocal<LookupKey> LOOKUP_KEY = ThreadLocal.withInitial(LookupKey::new);

    private static final class LookupKey {
        Object target;
        int hash;

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (other instanceof WeakKey) {
                Object ref = ((WeakKey) other).get();
                return ref != null && ref == this.target;
            }
            if (other instanceof LookupKey) {
                return this.target == ((LookupKey) other).target;
            }
            return false;
        }
    }

    private static final class WeakKey extends WeakReference<Object> {
        final int hash;

        WeakKey(Object referent, ReferenceQueue<Object> queue) {
            super(referent, queue);
            this.hash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            Object ref = get();
            if (ref == null) return false;
            if (other instanceof WeakKey) {
                return ref == ((WeakKey) other).get();
            }
            if (other instanceof LookupKey) {
                return ref == ((LookupKey) other).target;
            }
            return false;
        }
    }

    private void maybeExpunge() {
        if ((writeOps.incrementAndGet() & EXPUNGE_MASK) != 0) {
            return;
        }
        for (int i = 0; i < EXPUNGE_BATCH; i++) {
            Reference<?> ref = queue.poll();
            if (ref == null) {
                break;
            }
            backing.remove(ref);
        }
    }

    @Override
    public V get(Object key) {
        if (key == null) return null;
        LookupKey lk = LOOKUP_KEY.get();
        Object prevTarget = lk.target;
        int prevHash = lk.hash;
        lk.target = key;
        lk.hash = System.identityHashCode(key);
        try {
            return backing.get(lk);
        } finally {
            lk.target = prevTarget;
            lk.hash = prevHash;
        }
    }

    @Override
    public boolean containsKey(Object key) {
        return get(key) != null;
    }

    @Override
    public boolean containsValue(Object value) {
        return value != null && backing.containsValue(value);
    }

    @Override
    public V put(K key, V value) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        maybeExpunge();
        return backing.put(new WeakKey(key, queue), value);
    }

    @Override
    public V putIfAbsent(K key, V value) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        V existing = get(key);
        if (existing != null) {
            return existing;
        }
        maybeExpunge();
        return backing.putIfAbsent(new WeakKey(key, queue), value);
    }

    @Override
    public V remove(Object key) {
        if (key == null) return null;
        maybeExpunge();
        LookupKey lk = LOOKUP_KEY.get();
        Object prevTarget = lk.target;
        int prevHash = lk.hash;
        lk.target = key;
        lk.hash = System.identityHashCode(key);
        try {
            return backing.remove(lk);
        } finally {
            lk.target = prevTarget;
            lk.hash = prevHash;
        }
    }

    @Override
    public boolean remove(Object key, Object value) {
        if (key == null || value == null) return false;
        maybeExpunge();
        LookupKey lk = LOOKUP_KEY.get();
        Object prevTarget = lk.target;
        int prevHash = lk.hash;
        lk.target = key;
        lk.hash = System.identityHashCode(key);
        try {
            return backing.remove(lk, value);
        } finally {
            lk.target = prevTarget;
            lk.hash = prevHash;
        }
    }

    @Override
    public boolean replace(K key, V oldValue, V newValue) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(oldValue);
        Objects.requireNonNull(newValue);
        maybeExpunge();
        return backing.replace(new WeakKey(key, queue), oldValue, newValue);
    }

    @Override
    public V replace(K key, V value) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        maybeExpunge();
        return backing.replace(new WeakKey(key, queue), value);
    }

    @Override
    public void putAll(Map<? extends K, ? extends V> m) {
        if (m == null) return;
        for (Map.Entry<? extends K, ? extends V> e : m.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                put(e.getKey(), e.getValue());
            }
        }
    }

    @Override
    public void clear() {
        backing.clear();
        while (queue.poll() != null) {
            // drain
        }
    }

    @Override
    public int size() {
        return backing.size();
    }

    @Override
    public boolean isEmpty() {
        return backing.isEmpty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<K> keySet() {
        Set<K> out = new TranscenOwnSet<>();
        for (Object wk : backing.keySet()) {
            if (wk instanceof WeakKey) {
                Object ref = ((WeakKey) wk).get();
                if (ref != null) {
                    out.add((K) ref);
                }
            }
        }
        return out;
    }

    @Override
    public Collection<V> values() {
        List<V> out = new ArrayList<>();
        for (Map.Entry<Object, V> e : backing.entrySet()) {
            Object wk = e.getKey();
            if (wk instanceof WeakKey && ((WeakKey) wk).get() != null) {
                out.add(e.getValue());
            }
        }
        return out;
    }

    /** Zero-allocation live-key traversal with opportunistic stale-entry expunging. */
    @SuppressWarnings("unchecked")
    public void forEachLiveKey(java.util.function.Consumer<K> consumer) {
        if (consumer == null) return;
        for (Object wk : backing.keySet()) {
            if (wk instanceof WeakKey) {
                Object ref = ((WeakKey) wk).get();
                if (ref == null) {
                    backing.remove(wk);
                } else {
                    consumer.accept((K) ref);
                }
            }
        }
    }

    /** Zero-allocation short-circuiting live-key predicate with opportunistic stale-entry expunging. */
    @SuppressWarnings("unchecked")
    public boolean anyLiveKey(java.util.function.Predicate<K> predicate) {
        if (predicate == null) return false;
        for (Object wk : backing.keySet()) {
            if (wk instanceof WeakKey) {
                Object ref = ((WeakKey) wk).get();
                if (ref == null) {
                    backing.remove(wk);
                } else if (predicate.test((K) ref)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Zero-allocation conditional removal of live keys (and any cleared weak keys). */
    @SuppressWarnings("unchecked")
    public void removeKeysIf(java.util.function.Predicate<K> predicate) {
        if (predicate == null) return;
        for (Object wk : backing.keySet()) {
            if (wk instanceof WeakKey) {
                Object ref = ((WeakKey) wk).get();
                if (ref == null || predicate.test((K) ref)) {
                    backing.remove(wk);
                }
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public Set<Map.Entry<K, V>> entrySet() {
        Set<Map.Entry<K, V>> out = new TranscenOwnSet<>();
        for (Map.Entry<Object, V> e : backing.entrySet()) {
            Object wk = e.getKey();
            if (wk instanceof WeakKey) {
                Object ref = ((WeakKey) wk).get();
                if (ref != null) {
                    out.add(new AbstractMap.SimpleEntry<>((K) ref, e.getValue()));
                }
            }
        }
        return out;
    }
}
