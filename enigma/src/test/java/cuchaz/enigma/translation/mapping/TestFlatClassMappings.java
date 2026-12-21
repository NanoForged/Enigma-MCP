package cuchaz.enigma.translation.mapping;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import cuchaz.enigma.Enigma;
import cuchaz.enigma.EnigmaProject;
import cuchaz.enigma.ProgressListener;
import cuchaz.enigma.analysis.index.JarIndex;
import cuchaz.enigma.translation.mapping.serde.MappingFileNameFormat;
import cuchaz.enigma.translation.mapping.serde.MappingFormat;
import cuchaz.enigma.translation.mapping.serde.MappingSaveParameters;
import cuchaz.enigma.translation.mapping.tree.EntryTree;
import cuchaz.enigma.translation.mapping.tree.HashEntryTree;
import cuchaz.enigma.translation.representation.entry.ClassEntry;
import cuchaz.enigma.translation.representation.entry.FieldEntry;
import cuchaz.enigma.translation.representation.entry.MethodEntry;
import cuchaz.enigma.utils.validation.ValidationContext;

public class TestFlatClassMappings {
	private static final MappingSaveParameters PARAMETERS = new MappingSaveParameters(MappingFileNameFormat.BY_DEOBF);
	private static final ProgressListener PROGRESS = ProgressListener.none();

	@Rule
	public TemporaryFolder temp = new TemporaryFolder();

	@Test
	public void keepBinaryNamesAndUnnamedOwners() throws Exception {
		ClassEntry flat = new ClassEntry("p/class_1");
		ClassEntry outer = new ClassEntry("p/class_2");
		ClassEntry nested = new ClassEntry("p/class_2$Inner");
		ClassEntry unnamed = new ClassEntry("p/class_3");
		MethodEntry method = MethodEntry.parse("p/class_3", "m", "()V");
		EntryTree<EntryMapping> mappings = new HashEntryTree<>();
		mappings.insert(flat, new EntryMapping("named/Host$Member$Leaf", "nested binary name"));
		mappings.insert(outer, new EntryMapping("named/Outer"));
		mappings.insert(nested, new EntryMapping("Child"));
		mappings.insert(unnamed, new EntryMapping(null, "still unnamed"));
		mappings.insert(method, new EntryMapping("run"));

		for (MappingFormat format : List.of(MappingFormat.ENIGMA_DIRECTORY, MappingFormat.ENIGMA_FILE, MappingFormat.TINY_V2)) {
			Path output = temp.getRoot().toPath().resolve(format.name());
			format.write(mappings, output, PROGRESS, PARAMETERS);
			EntryTree<EntryMapping> loaded = format.read(output, PROGRESS, PARAMETERS, null);
			Assert.assertEquals(mappings.get(flat), loaded.get(flat));
			Assert.assertEquals(mappings.get(outer), loaded.get(outer));
			Assert.assertEquals(mappings.get(nested), loaded.get(nested));
			Assert.assertEquals(mappings.get(unnamed), loaded.get(unnamed));
			Assert.assertEquals(mappings.get(method), loaded.get(method));
		}
	}

	@Test
	public void editingByDisplayNameKeepsOneSourceRootAfterReload() throws Exception {
		EnigmaProject project = Enigma.create().openJar(Path.of("build/test-obf/loneClass.jar"), List.of(), PROGRESS);
		ClassEntry source = new ClassEntry("a");
		EntryTree<EntryMapping> mappings = new HashEntryTree<>();
		mappings.insert(source, new EntryMapping("named/Host$Member", "original"));
		Path output = temp.newFolder().toPath();
		MappingFormat format = MappingFormat.ENIGMA_DIRECTORY;
		format.write(mappings, output, PROGRESS, PARAMETERS);
		project.setMappings(format.read(output, PROGRESS, PARAMETERS, project.getJarIndex()));
		EntryRemapper mapper = project.getMapper();
		ValidationContext vc = new ValidationContext();
		EntryUtil.applyChange(vc, project, mapper, EntryChange.modify(new ClassEntry("named/Host$Member")).withDeobfName("named/Host$Renamed"));
		vc.throwOnError();
		EntryUtil.applyChange(vc, project, mapper, EntryChange.modify(new ClassEntry("named/Host$Renamed")).withJavadoc("edited"));
		vc.throwOnError();
		Assert.assertEquals(1, mapper.getObfToDeobf().getRootNodes().count());
		format.save(mapper, output, PROGRESS, PARAMETERS, false);
		Assert.assertFalse(Files.exists(output.resolve("named/Host$Member.mapping")));
		EntryTree<EntryMapping> loaded = format.read(output, PROGRESS, PARAMETERS, project.getJarIndex());
		Assert.assertEquals(new EntryMapping("named/Host$Renamed", "edited"), loaded.get(source));
		Assert.assertEquals(1, loaded.getRootNodes().count());

		ValidationContext stale = new ValidationContext();
		EntryUtil.applyChange(stale, project, mapper, EntryChange.modify(new ClassEntry("named/Host$Member")).withJavadoc("stale"));
		Assert.assertFalse(stale.canProceed());
		Assert.assertFalse(mapper.isDirty());
		Assert.assertEquals(1, mapper.getObfToDeobf().getRootNodes().count());
	}

	@Test
	public void memberOnlyChangesReuseTheLegacyShortPath() throws Exception {
		Path dir = temp.newFolder().toPath();
		Path legacy = Files.createDirectory(dir.resolve("named")).resolve("Leaf.mapping");
		Files.writeString(legacy, "CLASS a named/Host$Leaf\n\tFIELD x count I\n");
		MappingFormat format = MappingFormat.ENIGMA_DIRECTORY;
		EntryTree<EntryMapping> mappings = format.read(dir, PROGRESS, PARAMETERS, null);
		EntryRemapper mapper = EntryRemapper.mapped(JarIndex.empty(), mappings);
		FieldEntry field = FieldEntry.parse("a", "x", "I");
		mapper.getObfToDeobf().insert(field, new EntryMapping("size"));
		format.save(mapper, dir, PROGRESS, PARAMETERS, false);
		Assert.assertFalse(mapper.isDirty());
		Assert.assertFalse(Files.exists(dir.resolve("named/Host$Leaf.mapping")));
		Assert.assertEquals("CLASS a named/Host$Leaf\n\tFIELD x size I\n", Files.readString(legacy));
	}

	@Test
	public void repeatedFullExportsKeepOneFilePerSource() throws Exception {
		Path dir = temp.newFolder().toPath().resolve(".");
		Path legacy = Files.createDirectory(dir.resolve("named")).resolve("Leaf.mapping");
		Path regular = dir.resolve("named/Host.mapping");
		Files.writeString(legacy, "CLASS a named/Host$Leaf\n");
		Files.writeString(regular, "CLASS b named/Host\n");
		MappingFormat format = MappingFormat.ENIGMA_DIRECTORY;
		EntryTree<EntryMapping> mappings = format.read(dir, PROGRESS, PARAMETERS, null);
		ClassEntry source = new ClassEntry("a");
		format.write(mappings, dir, PROGRESS, PARAMETERS);
		Assert.assertTrue(Files.exists(legacy));
		Assert.assertEquals("CLASS b named/Host\n", Files.readString(regular));
		Assert.assertFalse(Files.exists(dir.resolve("named/Host$Leaf.mapping")));

		mappings.insert(source, new EntryMapping("named/Host$NewLeaf"));
		format.write(mappings, dir, PROGRESS, PARAMETERS);
		Assert.assertFalse(Files.exists(legacy));
		Assert.assertEquals("CLASS b named/Host\n", Files.readString(regular));
		Assert.assertEquals("CLASS a named/Host$NewLeaf\n", Files.readString(dir.resolve("named/Host$NewLeaf.mapping")));
		Assert.assertEquals(mappings.get(source), format.read(dir, PROGRESS, PARAMETERS, null).get(source));
	}

	@Test
	public void editsDuringSaveRemainPendingForTheNextSave() throws Exception {
		Path dir = temp.newFolder().toPath();
		MappingFormat format = MappingFormat.ENIGMA_DIRECTORY;
		ClassEntry source = new ClassEntry("a");
		EntryRemapper mapper = EntryRemapper.empty(JarIndex.empty());
		mapper.getObfToDeobf().insert(source, new EntryMapping("First"));
		ProgressListener editDuringWrite = new ProgressListener() {
			@Override
			public void init(int totalWork, String title) {
				mapper.getObfToDeobf().insert(source, new EntryMapping("Second"));
			}

			@Override
			public void step(int numDone, String message) {
			}
		};
		format.save(mapper, dir, editDuringWrite, PARAMETERS, false);
		Assert.assertTrue(mapper.isDirty());
		Assert.assertEquals("CLASS a First\n", Files.readString(dir.resolve("First.mapping")));
		format.save(mapper, dir, PROGRESS, PARAMETERS, false);
		Assert.assertFalse(mapper.isDirty());
		Assert.assertFalse(Files.exists(dir.resolve("First.mapping")));
		Assert.assertEquals("CLASS a Second\n", Files.readString(dir.resolve("Second.mapping")));
	}

	@Test
	public void conflictingDestinationPreservesOriginalFilesAndPendingEdit() throws Exception {
		Path dir = temp.newFolder().toPath();
		Path original = dir.resolve("Old.mapping");
		Path unrelated = dir.resolve("Other.mapping");
		Files.writeString(original, "CLASS a Old\n");
		Files.writeString(unrelated, "CLASS b Other\n");
		MappingFormat format = MappingFormat.ENIGMA_DIRECTORY;
		EntryTree<EntryMapping> mappings = format.read(dir, PROGRESS, PARAMETERS, null);
		EntryRemapper mapper = EntryRemapper.mapped(JarIndex.empty(), mappings);
		ClassEntry source = new ClassEntry("a");
		mapper.getObfToDeobf().insert(source, new EntryMapping("Other"));
		Assert.assertThrows(UncheckedIOException.class, () -> format.save(mapper, dir, PROGRESS, PARAMETERS, false));
		Assert.assertTrue(mapper.isDirty());
		Assert.assertEquals("CLASS a Old\n", Files.readString(original));
		Assert.assertEquals("CLASS b Other\n", Files.readString(unrelated));
		mapper.getObfToDeobf().insert(source, new EntryMapping("Host$Other"));
		format.save(mapper, dir, PROGRESS, PARAMETERS, false);
		Assert.assertFalse(mapper.isDirty());
		Assert.assertFalse(Files.exists(original));
		Assert.assertEquals("CLASS a Host$Other\n", Files.readString(dir.resolve("Host$Other.mapping")));
		Assert.assertEquals("CLASS b Other\n", Files.readString(unrelated));
	}
}
