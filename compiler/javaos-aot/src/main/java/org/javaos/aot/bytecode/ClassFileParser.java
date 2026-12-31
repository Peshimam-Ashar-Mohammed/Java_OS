package org.javaos.aot.bytecode;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.javaos.aot.bytecode.ClassFile.ClassRef;
import org.javaos.aot.bytecode.ClassFile.ConstantPool;
import org.javaos.aot.bytecode.ClassFile.DoubleEntry;
import org.javaos.aot.bytecode.ClassFile.Dynamic;
import org.javaos.aot.bytecode.ClassFile.Entry;
import org.javaos.aot.bytecode.ClassFile.FieldRef;
import org.javaos.aot.bytecode.ClassFile.FloatEntry;
import org.javaos.aot.bytecode.ClassFile.IntegerEntry;
import org.javaos.aot.bytecode.ClassFile.InterfaceMethodRef;
import org.javaos.aot.bytecode.ClassFile.InvokeDynamic;
import org.javaos.aot.bytecode.ClassFile.LongEntry;
import org.javaos.aot.bytecode.ClassFile.MethodHandle;
import org.javaos.aot.bytecode.ClassFile.MethodInfo;
import org.javaos.aot.bytecode.ClassFile.MethodRef;
import org.javaos.aot.bytecode.ClassFile.MethodType;
import org.javaos.aot.bytecode.ClassFile.ModuleEntry;
import org.javaos.aot.bytecode.ClassFile.NameAndType;
import org.javaos.aot.bytecode.ClassFile.PackageEntry;
import org.javaos.aot.bytecode.ClassFile.StringRef;
import org.javaos.aot.bytecode.ClassFile.Utf8;
import org.javaos.aot.compiler.AotCompilationException;

/**
 * Pure-Java parser for JVM {@code .class} files (supports up to Java 21 / classfile version 65).
 */
public final class ClassFileParser {

    private static final int CLASS_MAGIC = 0xCAFE_BABE;
    private static final int MAX_SUPPORTED_MAJOR = 65;

    private ClassFileParser() {
    }

    public static ClassFile parse(byte[] bytes) {
        if (bytes == null || bytes.length < 10) {
            throw new AotCompilationException("Class file is null or too short");
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int magic = in.readInt();
            if (magic != CLASS_MAGIC) {
                throw new AotCompilationException(
                        "Invalid classfile magic: 0x" + Integer.toHexString(magic));
            }

            int minor = in.readUnsignedShort();
            int major = in.readUnsignedShort();
            if (major > MAX_SUPPORTED_MAJOR) {
                throw new AotCompilationException(
                        "Unsupported classfile major version: " + major + " (max " + MAX_SUPPORTED_MAJOR + ")");
            }

            ConstantPool cp = parseConstantPool(in);

            in.readUnsignedShort(); // access_flags
            int thisClassIdx = in.readUnsignedShort();
            int superClassIdx = in.readUnsignedShort();

            String thisClass = cp.getClassName(thisClassIdx);
            String superClass = superClassIdx == 0 ? null : cp.getClassName(superClassIdx);

            int interfacesCount = in.readUnsignedShort();
            skipBytes(in, interfacesCount * 2L);

            int fieldsCount = in.readUnsignedShort();
            List<ClassFile.FieldInfo> fields = new ArrayList<>(fieldsCount);
            for (int i = 0; i < fieldsCount; i++) {
                int fAccess = in.readUnsignedShort();
                String fName = cp.getUtf8(in.readUnsignedShort());
                String fDesc = cp.getUtf8(in.readUnsignedShort());
                skipAttributes(in);
                fields.add(new ClassFile.FieldInfo(fAccess, fName, fDesc));
            }

            int methodsCount = in.readUnsignedShort();
            List<MethodInfo> methods = new ArrayList<>(methodsCount);
            for (int i = 0; i < methodsCount; i++) {
                int access = in.readUnsignedShort();
                String name = cp.getUtf8(in.readUnsignedShort());
                String desc = cp.getUtf8(in.readUnsignedShort());
                CodeData codeData = readCodeAttribute(in, cp);
                methods.add(new MethodInfo(access, name, desc, codeData.maxStack(), codeData.maxLocals(), codeData.code()));
            }

            return new ClassFile(minor, major, thisClass, superClass, cp, List.copyOf(fields), List.copyOf(methods));
        } catch (IOException ex) {
            throw new AotCompilationException("Failed to parse classfile", ex);
        }
    }

    private static ConstantPool parseConstantPool(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        Entry[] entries = new Entry[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> entries[i] = new Utf8(in.readUTF());
                case 3 -> entries[i] = new IntegerEntry(in.readInt());
                case 4 -> entries[i] = new FloatEntry(in.readFloat());
                case 5 -> {
                    entries[i] = new LongEntry(in.readLong());
                    i++; // 8-byte constants occupy two slots
                }
                case 6 -> {
                    entries[i] = new DoubleEntry(in.readDouble());
                    i++;
                }
                case 7 -> entries[i] = new ClassRef(in.readUnsignedShort());
                case 8 -> entries[i] = new StringRef(in.readUnsignedShort());
                case 9 -> entries[i] = new FieldRef(in.readUnsignedShort(), in.readUnsignedShort());
                case 10 -> entries[i] = new MethodRef(in.readUnsignedShort(), in.readUnsignedShort());
                case 11 -> entries[i] = new InterfaceMethodRef(in.readUnsignedShort(), in.readUnsignedShort());
                case 12 -> entries[i] = new NameAndType(in.readUnsignedShort(), in.readUnsignedShort());
                case 15 -> entries[i] = new MethodHandle(in.readUnsignedByte(), in.readUnsignedShort());
                case 16 -> entries[i] = new MethodType(in.readUnsignedShort());
                case 17 -> entries[i] = new Dynamic(in.readUnsignedShort(), in.readUnsignedShort());
                case 18 -> entries[i] = new InvokeDynamic(in.readUnsignedShort(), in.readUnsignedShort());
                case 19 -> entries[i] = new ModuleEntry(in.readUnsignedShort());
                case 20 -> entries[i] = new PackageEntry(in.readUnsignedShort());
                default -> throw new AotCompilationException("Unknown constant pool tag: " + tag + " at index " + i);
            }
        }
        return new ConstantPool(entries);
    }

    private record CodeData(int maxStack, int maxLocals, byte[] code) {
    }

    private static CodeData readCodeAttribute(DataInputStream in, ConstantPool cp) throws IOException {
        int attrCount = in.readUnsignedShort();
        int maxStack = 0;
        int maxLocals = 0;
        byte[] code = new byte[0];
        for (int i = 0; i < attrCount; i++) {
            String attrName = cp.getUtf8(in.readUnsignedShort());
            long attrLen = Integer.toUnsignedLong(in.readInt());
            if ("Code".equals(attrName)) {
                maxStack = in.readUnsignedShort();
                maxLocals = in.readUnsignedShort();
                int codeLen = in.readInt();
                code = in.readNBytes(codeLen);
                if (code.length != codeLen) {
                    throw new AotCompilationException("Truncated Code attribute");
                }
                int excLen = in.readUnsignedShort();
                skipBytes(in, excLen * 8L);
                skipAttributes(in);
            } else {
                skipBytes(in, attrLen);
            }
        }
        return new CodeData(maxStack, maxLocals, code);
    }

    private static void skipAttributes(DataInputStream in) throws IOException {
        int attrCount = in.readUnsignedShort();
        for (int i = 0; i < attrCount; i++) {
            in.readUnsignedShort(); // name_index
            long len = Integer.toUnsignedLong(in.readInt());
            skipBytes(in, len);
        }
    }

    private static void skipBytes(DataInputStream in, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new AotCompilationException("Unexpected end of classfile");
                }
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }
}
