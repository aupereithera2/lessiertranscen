package net.minecraftforge.lessiertranscen;

import java.util.AbstractSet;
import java.util.Iterator;

/**
 * Self-contained insertion-ordered set backed by {@link TranscenOwnMap}.
 * Completely immune to third-party bootstrap hooks woven into JDK {@code HashSet}/{@code HashMap}.
 */
final class TranscenOwnSet<E> extends AbstractSet<E>
{
    private static final Object PRESENT = new Object();
    private final TranscenOwnMap<E, Object> map;

    TranscenOwnSet()
    {
        this.map = new TranscenOwnMap<E, Object>();
    }

    TranscenOwnSet(int initialCapacity)
    {
        this.map = new TranscenOwnMap<E, Object>(initialCapacity);
    }

    @Override
    public final int size()
    {
        return map.size();
    }

    @Override
    public final boolean isEmpty()
    {
        return map.isEmpty();
    }

    @Override
    public final boolean contains(Object o)
    {
        return map.containsKey(o);
    }

    @Override
    public final boolean add(E e)
    {
        return map.put(e, PRESENT) == null;
    }

    @Override
    public final boolean remove(Object o)
    {
        return map.remove(o) != null;
    }

    @Override
    public final void clear()
    {
        map.clear();
    }

    @Override
    public final Iterator<E> iterator()
    {
        return map.keySet().iterator();
    }
}
