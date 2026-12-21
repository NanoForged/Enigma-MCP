package cuchaz.enigma.bytecode.translators;

import java.util.List;

import org.objectweb.asm.AnnotationVisitor;

import cuchaz.enigma.analysis.index.JarIndex;
import cuchaz.enigma.translation.Translator;
import cuchaz.enigma.translation.representation.TypeDescriptor;
import cuchaz.enigma.translation.representation.entry.ClassEntry;
import cuchaz.enigma.translation.representation.entry.FieldEntry;
import cuchaz.enigma.translation.representation.entry.MethodEntry;
import cuchaz.enigma.translation.representation.entry.ParentedEntry;

public class TranslationAnnotationVisitor extends AnnotationVisitor {
	private final Translator translator;
	private final ClassEntry annotationEntry;
	private final JarIndex jarIndex;

	public TranslationAnnotationVisitor(Translator translator, ClassEntry annotationEntry, int api, AnnotationVisitor av) {
		this(translator, annotationEntry, null, api, av);
	}

	public TranslationAnnotationVisitor(Translator translator, ClassEntry annotationEntry, JarIndex jarIndex,
			int api, AnnotationVisitor av) {
		super(api, av);
		this.translator = translator;
		this.annotationEntry = annotationEntry;
		this.jarIndex = jarIndex;
	}

	@Override
	public void visit(String name, Object value) {
		super.visit(translateElementName(name), AsmObjectTranslator.translateValue(translator, value));
	}

	@Override
	public AnnotationVisitor visitArray(String name) {
		return new TranslationAnnotationVisitor(translator, annotationEntry, jarIndex, api,
				super.visitArray(translateElementName(name)));
	}

	@Override
	public AnnotationVisitor visitAnnotation(String name, String desc) {
		TypeDescriptor type = new TypeDescriptor(desc);
		String translatedName = translateElementName(name);
		TypeDescriptor translatedType = translator.translate(type);
		AnnotationVisitor nested = super.visitAnnotation(translatedName, translatedType.toString());
		return new TranslationAnnotationVisitor(translator, type.getTypeEntry(), jarIndex, api, nested);
	}

	@Override
	public void visitEnum(String name, String desc, String value) {
		TypeDescriptor type = new TypeDescriptor(desc);
		FieldEntry enumField = translator.translate(new FieldEntry(type.getTypeEntry(), value, type));
		super.visitEnum(translateElementName(name), translator.translate(type).toString(), enumField.getName());
	}

	private String translateElementName(String name) {
		if (name == null || jarIndex == null) {
			return name;
		}

		for (ParentedEntry<?> child : jarIndex.getChildrenByClass().getOrDefault(annotationEntry, List.of())) {
			if (child instanceof MethodEntry method && method.getName().equals(name)) {
				return translator.translate(method).getName();
			}
		}

		return name;
	}
}
