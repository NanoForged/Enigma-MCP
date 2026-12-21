package cuchaz.enigma.bytecode.translators;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.TypePath;

import cuchaz.enigma.analysis.index.JarIndex;
import cuchaz.enigma.translation.Translator;
import cuchaz.enigma.translation.representation.TypeDescriptor;
import cuchaz.enigma.translation.representation.entry.FieldDefEntry;

public class TranslationFieldVisitor extends FieldVisitor {
	private final FieldDefEntry fieldEntry;
	private final Translator translator;
	private final JarIndex jarIndex;

	public TranslationFieldVisitor(Translator translator, FieldDefEntry fieldEntry, int api, FieldVisitor fv) {
		this(translator, null, fieldEntry, api, fv);
	}

	public TranslationFieldVisitor(Translator translator, JarIndex jarIndex, FieldDefEntry fieldEntry,
			int api, FieldVisitor fv) {
		super(api, fv);
		this.translator = translator;
		this.fieldEntry = fieldEntry;
		this.jarIndex = jarIndex;
	}

	@Override
	public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
		TypeDescriptor originalDesc = new TypeDescriptor(desc);
		TypeDescriptor typeDesc = translator.translate(originalDesc);
		AnnotationVisitor av = super.visitAnnotation(typeDesc.toString(), visible);
		return new TranslationAnnotationVisitor(translator, originalDesc.getTypeEntry(), jarIndex, api, av);
	}

	@Override
	public AnnotationVisitor visitTypeAnnotation(int typeRef, TypePath typePath, String desc, boolean visible) {
		TypeDescriptor originalDesc = new TypeDescriptor(desc);
		TypeDescriptor typeDesc = translator.translate(originalDesc);
		AnnotationVisitor av = super.visitTypeAnnotation(typeRef, typePath, typeDesc.toString(), visible);
		return new TranslationAnnotationVisitor(translator, originalDesc.getTypeEntry(), jarIndex, api, av);
	}
}
