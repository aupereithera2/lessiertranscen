package net.minecraftforge.lessiertranscen;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/**
 * Self-contained insertion-ordered hash map owned by {@code net.minecraftforge.lessiertranscen}.
 * Never delegates to {@code java.util.HashMap}, {@code LinkedHashMap}, {@code ConcurrentHashMap},
 * {@code ArrayList}, or {@code Arrays.fill}, making all mutations and removals completely immune
 * to third-party bootstrap hooks woven into JDK collections.
 */
final class TranscenOwnMap<K, V> extends AbstractMap<K, V>
{
    static final class Node<K, V> implements Map.Entry<K, V>
    {
        final int hash;
        final K key;
        V value;
        Node<K, V> bucketNext;
        Node<K, V> orderPrev;
        Node<K, V> orderNext;

        Node(int hash, K key, V value)
        {
            this.hash = hash;
            this.key = key;
            this.value = value;
        }

        @Override
        public final K getKey()
        {
            return key;
        }

        @Override
        public final V getValue()
        {
            return value;
        }

        @Override
        public final V setValue(V newValue)
        {
            V old = this.value;
            this.value = newValue;
            return old;
        }

        @Override
        public final int hashCode()
        {
            return Objects.hashCode(key) ^ Objects.hashCode(value);
        }

        @Override
        public final boolean equals(Object o)
        {
            if (o == this) return true;
            if (!(o instanceof Map.Entry<?, ?>)) return false;
            Map.Entry<?, ?> e = (Map.Entry<?, ?>) o;
            return Objects.equals(key, e.getKey()) && Objects.equals(value, e.getValue());
        }
    }

    private Node<K, V>[] table;
    Node<K, V> head;
    private Node<K, V> tail;
    int count;
    private int threshold;

    @SuppressWarnings("unchecked")
    TranscenOwnMap(int initialCapacity)
    {
        int cap = 16;
        while (cap < initialCapacity && cap < (1 << 29))
        {
            cap <<= 1;
        }
        this.table = (Node<K, V>[]) new Node<?, ?>[cap];
        this.threshold = (cap * 3) >>> 2;
    }

    TranscenOwnMap()
    {
        this(16);
    }

    private static int smear(Object key)
    {
        if (key == null) return 0;
        int h = key.hashCode();
        return h ^ (h >>> 16);
    }

    @Override
    public final synchronized int size()
    {
        return count;
    }

    @Override
    public final synchronized boolean isEmpty()
    {
        return count == 0;
    }

    private Node<K, V> findNode(Object key)
    {
        Node<K, V>[] tab = table;
        int h = smear(key);
        int idx = h & (tab.length - 1);
        for (Node<K, V> n = tab[idx]; n != null; n = n.bucketNext)
        {
            if (n.hash == h && Objects.equals(n.key, key))
            {
                return n;
            }
        }
        return null;
    }

    @Override
    public final synchronized boolean containsKey(Object key)
    {
        return findNode(key) != null;
    }

    @Override
    public final synchronized V get(Object key)
    {
        Node<K, V> n = findNode(key);
        return n != null ? n.value : null;
    }

    @Override
    public final synchronized V putIfAbsent(K key, V value)
    {
        Node<K, V> existing = findNode(key);
        if (existing != null && existing.value != null)
        {
            return existing.value;
        }
        return put(key, value);
    }

    @Override
    public final synchronized V put(K key, V value)
    {
        int h = smear(key);
        int idx = h & (table.length - 1);
        for (Node<K, V> n = table[idx]; n != null; n = n.bucketNext)
        {
            if (n.hash == h && Objects.equals(n.key, key))
            {
                V old = n.value;
                n.value = value;
                return old;
            }
        }
        Node<K, V> node = new Node<K, V>(h, key, value);
        node.bucketNext = table[idx];
        table[idx] = node;
        linkOrderLast(node);
        if (++count > threshold)
        {
            resize();
        }
        return null;
    }

    @Override
    public final synchronized V remove(Object key)
    {
        Node<K, V> tab[] = table;
        int h = smear(key);
        int idx = h & (tab.length - 1);
        Node<K, V> prev = null;
        for (Node<K, V> n = tab[idx]; n != null; prev = n, n = n.bucketNext)
        {
            if (n.hash == h && Objects.equals(n.key, key))
            {
                if (prev == null)
                {
                    tab[idx] = n.bucketNext;
                } else
                {
                    prev.bucketNext = n.bucketNext;
                }
                n.bucketNext = null;
                unlinkOrder(n);
                count--;
                return n.value;
            }
        }
        return null;
    }

    final synchronized void removeNodeDirect(Node<K, V> target)
    {
        Node<K, V>[] tab = table;
        int idx = target.hash & (tab.length - 1);
        Node<K, V> prev = null;
        for (Node<K, V> n = tab[idx]; n != null; prev = n, n = n.bucketNext)
        {
            if (n == target)
            {
                if (prev == null)
                {
                    tab[idx] = n.bucketNext;
                } else
                {
                    prev.bucketNext = n.bucketNext;
                }
                n.bucketNext = null;
                unlinkOrder(n);
                count--;
                return;
            }
        }
    }

    @Override
    public final synchronized void clear()
    {
        Node<K, V>[] tab = table;
        for (int i = 0; i < tab.length; i++)
        {
            tab[i] = null;
        }
        head = null;
        tail = null;
        count = 0;
    }

    private void linkOrderLast(Node<K, V> node)
    {
        Node<K, V> last = tail;
        tail = node;
        if (last == null)
        {
            head = node;
        } else
        {
            node.orderPrev = last;
            last.orderNext = node;
        }
    }

    private void unlinkOrder(Node<K, V> node)
    {
        Node<K, V> p = node.orderPrev;
        Node<K, V> n = node.orderNext;
        if (p == null)
        {
            head = n;
        } else
        {
            p.orderNext = n;
            node.orderPrev = null;
        }
        if (n == null)
        {
            tail = p;
        } else
        {
            n.orderPrev = p;
            node.orderNext = null;
        }
    }

    @SuppressWarnings("unchecked")
    private void resize()
    {
        int newCap = table.length << 1;
        if (newCap <= 0) return;
        Node<K, V>[] newTab = (Node<K, V>[]) new Node<?, ?>[newCap];
        int mask = newCap - 1;
        for (Node<K, V> n = head; n != null; n = n.orderNext)
        {
            int idx = n.hash & mask;
            n.bucketNext = newTab[idx];
            newTab[idx] = n;
        }
        table = newTab;
        threshold = (newCap * 3) >>> 2;
    }

    @Override
    public final Set<Map.Entry<K, V>> entrySet()
    {
        return new AbstractSet<Map.Entry<K, V>>()
        {
            @Override
            public final int size()
            {
                return count;
            }

            @Override
            public final void clear()
            {
                TranscenOwnMap.this.clear();
            }

            @Override
            public final Iterator<Map.Entry<K, V>> iterator()
            {
                return new Iterator<Map.Entry<K, V>>()
                {
                    private Node<K, V> next = head;
                    private Node<K, V> current;

                    @Override
                    public final boolean hasNext()
                    {
                        return next != null;
                    }

                    @Override
                    public final Map.Entry<K, V> next()
                    {
                        if (next == null) throw new NoSuchElementException();
                        current = next;
                        next = next.orderNext;
                        return current;
                    }

                    @Override
                    public final void remove()
                    {
                        if (current == null) throw new IllegalStateException();
                        Node<K, V> toRemove = current;
                        current = null;
                        removeNodeDirect(toRemove);
                    }
                };
            }
        };
    }
}
