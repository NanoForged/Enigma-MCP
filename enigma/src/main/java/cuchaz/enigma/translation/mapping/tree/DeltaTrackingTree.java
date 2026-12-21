package cuchaz.enigma.translation.mapping.tree;

import java.util.AbstractCollection;
import java.util.Collection;
import java.util.Iterator;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import cuchaz.enigma.translation.Translator;
import cuchaz.enigma.translation.mapping.EntryMap;
import cuchaz.enigma.translation.mapping.EntryMapping;
import cuchaz.enigma.translation.mapping.EntryResolver;
import cuchaz.enigma.translation.mapping.MappingDelta;
import cuchaz.enigma.translation.representation.entry.Entry;

public class DeltaTrackingTree<T> extends AbstractCollection<EntryTreeNode<T>> implements EntryTree<T> {
	private final EntryTree<T> delegate;
	private final Object saveLock = new Object();

	private EntryTree<T> deltaReference;
	private EntryTree<Object> changes = new HashEntryTree<>();
	private boolean saving;

	public DeltaTrackingTree(EntryTree<T> delegate) {
		this.delegate = delegate;
		this.deltaReference = new HashEntryTree<>(delegate);
	}

	public DeltaTrackingTree() {
		this(new HashEntryTree<>());
	}

	@Override
	public synchronized void insert(Entry<?> entry, T value) {
		trackChange(entry);
		delegate.insert(entry, value);
	}

	@Nullable
	@Override
	public synchronized T remove(Entry<?> entry) {
		trackChange(entry);
		return delegate.remove(entry);
	}

	public synchronized void trackChange(Entry<?> entry) {
		changes.insert(entry, MappingDelta.PLACEHOLDER);
	}

	@Nullable
	@Override
	public T get(Entry<?> entry) {
		return delegate.get(entry);
	}

	@Override
	public Collection<Entry<?>> getChildren(Entry<?> entry) {
		return delegate.getChildren(entry);
	}

	@Override
	public Collection<Entry<?>> getSiblings(Entry<?> entry) {
		return delegate.getSiblings(entry);
	}

	@Nullable
	@Override
	public EntryTreeNode<T> findNode(Entry<?> entry) {
		return delegate.findNode(entry);
	}

	@Override
	public Stream<EntryTreeNode<T>> getRootNodes() {
		return delegate.getRootNodes();
	}

	@Override
	public DeltaTrackingTree<T> translate(Translator translator, EntryResolver resolver, EntryMap<EntryMapping> mappings) {
		DeltaTrackingTree<T> translatedTree = new DeltaTrackingTree<>(delegate.translate(translator, resolver, mappings));
		translatedTree.changes = changes.translate(translator, resolver, mappings);
		return translatedTree;
	}

	@Override
	public Stream<Entry<?>> getAllEntries() {
		return delegate.getAllEntries();
	}

	@Override
	public boolean isEmpty() {
		return delegate.isEmpty();
	}

	@Override
	public Iterator<EntryTreeNode<T>> iterator() {
		return delegate.iterator();
	}

	@Override
	public int size() {
		return delegate.size();
	}

	public MappingDelta<T> takeDelta() {
		synchronized (saveLock) {
			synchronized (this) {
				MappingDelta<T> delta = new MappingDelta<>(deltaReference, changes);
				deltaReference = new HashEntryTree<>(delegate);
				changes = new HashEntryTree<>();
				return delta;
			}
		}
	}

	/** Serialize saves, but allow edits while the writer works on a stable snapshot. */
	public void save(BiConsumer<EntryTree<T>, MappingDelta<T>> writer) {
		synchronized (saveLock) {
			EntryTree<T> snapshot;
			MappingDelta<T> delta;

			synchronized (this) {
				snapshot = new HashEntryTree<>(delegate);
				delta = new MappingDelta<>(deltaReference, changes);
				changes = new HashEntryTree<>();
				saving = true;
			}

			try {
				writer.accept(snapshot, delta);
				deltaReference = snapshot;
			} catch (RuntimeException | Error e) {
				delta.getChanges().getAllEntries().forEach(this::trackChange);
				throw e;
			} finally {
				synchronized (this) {
					saving = false;
				}
			}
		}
	}

	public synchronized boolean isDirty() {
		return saving || !changes.isEmpty();
	}
}
