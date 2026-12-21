package cuchaz.enigma.bytecode.translators;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.RecordComponentVisitor;
import org.objectweb.asm.TypePath;

import cuchaz.enigma.analysis.index.JarIndex;
import cuchaz.enigma.translation.Translator;
import cuchaz.enigma.translation.representation.TypeDescriptor;

public class TranslationRecordComponentVisitor extends RecordComponentVisitor {
	private final Translator translator;
	private final JarIndex jarIndex;

	public TranslationRecordComponentVisitor(Translator translator, int api, RecordComponentVisitor rcv) {
		this(translator, null, api, rcv);
	}

	public TranslationRecordComponentVisitor(Translator translator, JarIndex jarIndex,
			int api, RecordComponentVisitor rcv) {
		super(api, rcv);
		this.translator = translator;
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
