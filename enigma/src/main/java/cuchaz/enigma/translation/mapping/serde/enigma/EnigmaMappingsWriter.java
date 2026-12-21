/*******************************************************************************
* Copyright (c) 2015 Jeff Martin.
* All rights reserved. This program and the accompanying materials
* are made available under the terms of the GNU Lesser General Public
* License v3.0 which accompanies this distribution, and is available at
* http://www.gnu.org/licenses/lgpl.html
*
* <p>Contributors:
*     Jeff Martin - initial API and implementation
******************************************************************************/

package cuchaz.enigma.translation.mapping.serde.enigma;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import cuchaz.enigma.ProgressListener;
import cuchaz.enigma.translation.MappingTranslator;
import cuchaz.enigma.translation.Translator;
import cuchaz.enigma.translation.mapping.AccessModifier;
import cuchaz.enigma.translation.mapping.EntryMapping;
import cuchaz.enigma.translation.mapping.MappingDelta;
import cuchaz.enigma.translation.mapping.VoidEntryResolver;
import cuchaz.enigma.translation.mapping.serde.LfPrintWriter;
import cuchaz.enigma.translation.mapping.serde.MappingFileNameFormat;
import cuchaz.enigma.translation.mapping.serde.MappingHelper;
import cuchaz.enigma.translation.mapping.serde.MappingSaveParameters;
import cuchaz.enigma.translation.mapping.tree.EntryTree;
import cuchaz.enigma.translation.mapping.tree.EntryTreeNode;
import cuchaz.enigma.translation.representation.entry.ClassEntry;
import cuchaz.enigma.translation.representation.entry.Entry;
import cuchaz.enigma.translation.representation.entry.FieldEntry;
import cuchaz.enigma.translation.representation.entry.LocalVariableEntry;
import cuchaz.enigma.translation.representation.entry.MethodEntry;
import cuchaz.enigma.utils.I18n;

public enum EnigmaMappingsWriter {
	DIRECTORY {
		@Override
		@ApiStatus.Internal
		public void write(EntryTree<EntryMapping> mappings, MappingDelta<EntryMapping> delta, Path directory, ProgressListener progress, MappingSaveParameters saveParameters) {
			// Compare scanned and generated paths in the same form before deleting stale files.
			Path path = directory.toAbsolutePath().normalize();
			boolean byName = saveParameters.getFileNameFormat() == MappingFileNameFormat.BY_DEOBF;
			Translator before = new MappingTranslator(delta.getBaseMappings(), VoidEntryResolver.INSTANCE);
			Translator after = new MappingTranslator(mappings, VoidEntryResolver.INSTANCE);
			Map<Path, ClassEntry> outputs = new HashMap<>();
			Set<Path> obsolete = new HashSet<>();

			try {
				// A full export has no previous names. Match the destination by source ID
				// so repeated exports can also find files renamed since the last export.
				boolean fullExport = byName && delta.getBaseMappings().isEmpty();
				Map<String, Path> previousFiles = fullExport ? indexSources(path) : Map.of();

				for (Entry<?> changed : delta.getChangedRoots().toList()) {
					ClassEntry source = (ClassEntry) changed;
					Path previous = fullExport ? previousFiles.get(source.getFullName())
							: existingPath(path, source, byName ? before.translate(source) : source);

					if (previous != null) {
						obsolete.add(previous);
					}

					if (isClassEmpty(mappings, source)) {
						continue;
					}

					ClassEntry newName = byName ? after.translate(source) : source;
					Path target = resolve(path, newName);

					if (previous != null && previous.equals(legacyPath(target))) {
						target = previous;
					}

					ClassEntry conflict = outputs.putIfAbsent(target, source);

					if (conflict != null) {
						throw new IOException("Mapping path collision for " + conflict + " and " + source + " at " + target);
					}
				}

				for (Map.Entry<Path, ClassEntry> output : outputs.entrySet()) {
					Path target = output.getKey();

					if (!obsolete.contains(target) && Files.exists(target) && !output.getValue().getFullName().equals(readSource(target))) {
						throw new IOException("Another class already owns " + target);
					}
				}

				progress.init(outputs.size(), I18n.translate("progress.mappings.writing"));
				AtomicInteger steps = new AtomicInteger();
				outputs.entrySet().parallelStream().forEach(output -> {
					ClassEntry source = output.getValue();
					progress.step(steps.getAndIncrement(), source.getFullName());

					try {
						Files.createDirectories(output.getKey().getParent());
						writeRoots(mappings, output.getKey(), List.of(source));
					} catch (IOException e) {
						throw new UncheckedIOException("Failed to write class " + source.getFullName(), e);
					}
				});

				// Wait for all replacements before removing stale paths, including name swaps.
				obsolete.removeAll(outputs.keySet());

				for (Path old : obsolete) {
					Files.deleteIfExists(old);
					Path parent = path.relativize(old).getParent();

					if (parent != null) {
						deleteDeadPackages(path, parent);
					}
				}
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		private Map<String, Path> indexSources(Path root) throws IOException {
			if (!Files.isDirectory(root)) {
				return Map.of();
			}

			Map<String, Path> files = new HashMap<>();

			try (var paths = Files.walk(root)) {
				for (Path file : paths.filter(p -> p.toString().endsWith(".mapping")).filter(Files::isRegularFile).toList()) {
					String source = readSource(file);

					if (source != null && files.putIfAbsent(source, file) != null) {
						throw new IOException("Duplicate mappings for " + source + " in " + files.get(source) + " and " + file);
					}
				}
			}

			return files;
		}

		private Path existingPath(Path root, ClassEntry source, ClassEntry name) throws IOException {
			Path expected = resolve(root, name);

			if (Files.isRegularFile(expected) && source.getFullName().equals(readSource(expected))) {
				return expected;
			}

			Path legacy = legacyPath(expected);
			return legacy != null && Files.isRegularFile(legacy) && source.getFullName().equals(readSource(legacy)) ? legacy : null;
		}

		// Some older Enigma directories stored Host$Member in Member.mapping.
		private Path legacyPath(Path expected) {
			String file = expected.getFileName().toString();
			int separator = file.lastIndexOf('$');
			return separator < 0 ? null : expected.resolveSibling(file.substring(separator + 1));
		}

		private String readSource(Path file) throws IOException {
			try (BufferedReader reader = Files.newBufferedReader(file)) {
				String first = reader.readLine();

				if (first == null) {
					return null;
				}

				String[] header = first.split("\\s+", 3);
				return header.length >= 2 && EnigmaFormat.CLASS.equals(header[0]) ? header[1] : null;
			}
		}

		private void deleteDeadPackages(Path root, Path packagePath) throws IOException {
			for (int i = packagePath.getNameCount() - 1; i >= 0; i--) {
				Path subPath = packagePath.subpath(0, i + 1);
				Path packagePart = root.resolve(subPath.toString());

				if (isEmpty(packagePart)) {
					Files.deleteIfExists(packagePart);
				}
			}
		}

		private boolean isEmpty(Path path) {
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(path)) {
				return !stream.iterator().hasNext();
			} catch (IOException e) {
				return false;
			}
		}

		private Path resolve(Path root, ClassEntry classEntry) {
			Path target = root.resolve(classEntry.getFullName() + ".mapping").normalize();

			if (!target.startsWith(root)) {
				throw new IllegalArgumentException("Mapping path outside directory: " + target);
			}

			return target;
		}
	};

	public static void writeFile(EntryTree<EntryMapping> mappings, Path path) throws IOException {
		List<ClassEntry> roots = mappings.getRootNodes()
				.map(node -> (ClassEntry) node.getEntry())
				.sorted()
				.toList();
		DIRECTORY.writeRoots(mappings, path, roots);
	}

	protected void writeRoots(EntryTree<EntryMapping> mappings, Path path, List<ClassEntry> roots) throws IOException {
		Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), ".enigma-", ".tmp");

		try {
			try (PrintWriter writer = new LfPrintWriter(Files.newBufferedWriter(temp))) {
				for (ClassEntry root : roots) {
					writeRoot(writer, mappings, root);
				}

				if (writer.checkError()) {
					throw new IOException("Failed to write mappings to " + path);
				}
			}

			try {
				Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	protected void writeRoot(PrintWriter writer, EntryTree<EntryMapping> mappings, ClassEntry classEntry) {
		Collection<Entry<?>> children = groupChildren(mappings.getChildren(classEntry));

		EntryMapping classEntryMapping = mappings.get(classEntry);

		if (classEntryMapping == null) {
			classEntryMapping = EntryMapping.DEFAULT;
		}

		writer.println(writeClass(classEntry, classEntryMapping).trim());

		if (classEntryMapping.javadoc() != null) {
			writeDocs(writer, classEntryMapping, 0);
		}

		for (Entry<?> child : children) {
			writeEntry(writer, mappings, child, 1);
		}
	}

	private void writeDocs(PrintWriter writer, EntryMapping mapping, int depth) {
		String jd = mapping.javadoc();

		if (jd != null) {
			for (String line : jd.split("\\R")) {
				writer.println(indent(EnigmaFormat.COMMENT + " " + MappingHelper.escape(line), depth + 1));
			}
		}
	}

	protected void writeEntry(PrintWriter writer, EntryTree<EntryMapping> mappings, Entry<?> entry, int depth) {
		EntryTreeNode<EntryMapping> node = mappings.findNode(entry);

		if (node == null) {
			return;
		}

		EntryMapping mapping = node.getValue();

		if (mapping == null) {
			mapping = EntryMapping.DEFAULT;
		}

		String line = null;

		if (entry instanceof ClassEntry classEntry) {
			line = writeClass(classEntry, mapping);
		} else if (entry instanceof MethodEntry methodEntry) {
			line = writeMethod(methodEntry, mapping);
		} else if (entry instanceof FieldEntry fieldEntry) {
			line = writeField(fieldEntry, mapping);
		} else if (entry instanceof LocalVariableEntry varEntry && varEntry.isArgument()) {
			line = writeArgument(varEntry, mapping);
		}

		if (line != null) {
			writer.println(indent(line, depth));
		}

		if (mapping.javadoc() != null) {
			writeDocs(writer, mapping, depth);
		}

		Collection<Entry<?>> children = groupChildren(node.getChildren());

		for (Entry<?> child : children) {
			writeEntry(writer, mappings, child, depth + 1);
		}
	}

	private Collection<Entry<?>> groupChildren(Collection<Entry<?>> children) {
		Collection<Entry<?>> result = new ArrayList<>(children.size());

		children.stream().filter(e -> e instanceof FieldEntry).map(e -> (FieldEntry) e).sorted().forEach(result::add);

		children.stream().filter(e -> e instanceof MethodEntry).map(e -> (MethodEntry) e).sorted().forEach(result::add);

		children.stream().filter(e -> e instanceof LocalVariableEntry).map(e -> (LocalVariableEntry) e).sorted().forEach(result::add);

		children.stream().filter(e -> e instanceof ClassEntry).map(e -> (ClassEntry) e).sorted().forEach(result::add);

		return result;
	}

	protected String writeClass(ClassEntry entry, @NotNull EntryMapping mapping) {
		StringBuilder builder = new StringBuilder(EnigmaFormat.CLASS + " ");
		builder.append(entry.getName()).append(' ');
		writeMapping(builder, mapping);

		return builder.toString();
	}

	protected String writeMethod(MethodEntry entry, @NotNull EntryMapping mapping) {
		StringBuilder builder = new StringBuilder(EnigmaFormat.METHOD + " ");
		builder.append(entry.getName()).append(' ');
		writeMapping(builder, mapping);

		builder.append(entry.getDesc().toString());

		return builder.toString();
	}

	protected String writeField(FieldEntry entry, @NotNull EntryMapping mapping) {
		StringBuilder builder = new StringBuilder(EnigmaFormat.FIELD + " ");
		builder.append(entry.getName()).append(' ');
		writeMapping(builder, mapping);

		builder.append(entry.getDesc().toString());

		return builder.toString();
	}

	protected String writeArgument(LocalVariableEntry entry, @NotNull EntryMapping mapping) {
		String parameter = EnigmaFormat.PARAMETER + " " + entry.getIndex();
		return mapping.targetName() == null ? parameter : parameter + ' ' + mapping.targetName();
	}

	private void writeMapping(StringBuilder builder, EntryMapping mapping) {
		if (mapping.targetName() != null) {
			builder.append(mapping.targetName()).append(' ');

			if (mapping.accessModifier() != AccessModifier.UNCHANGED) {
				builder.append(mapping.accessModifier().getFormattedName()).append(' ');
			}
		} else if (mapping.accessModifier() != AccessModifier.UNCHANGED) {
			builder.append("- ").append(mapping.accessModifier().getFormattedName()).append(' ');
		}
	}

	private String indent(String line, int depth) {
		StringBuilder builder = new StringBuilder();
		builder.append("\t".repeat(Math.max(0, depth)));
		builder.append(line.trim());
		return builder.toString();
	}

	protected boolean isClassEmpty(EntryTree<EntryMapping> mappings, ClassEntry classEntry) {
		Collection<Entry<?>> children = groupChildren(mappings.getChildren(classEntry));

		EntryMapping classEntryMapping = mappings.get(classEntry);
		return children.isEmpty() && (classEntryMapping == null || isMappingEmpty(classEntryMapping));
	}

	private boolean isMappingEmpty(EntryMapping mapping) {
		return mapping.targetName() == null && mapping.accessModifier() == AccessModifier.UNCHANGED && mapping.javadoc() == null;
	}

	@ApiStatus.Internal
	public void write(EntryTree<EntryMapping> mappings, MappingDelta<EntryMapping> mappingDelta, Path path,
			ProgressListener progressListener, MappingSaveParameters saveParameters) {
		throw new UnsupportedOperationException("Not implemented");
	}
}
