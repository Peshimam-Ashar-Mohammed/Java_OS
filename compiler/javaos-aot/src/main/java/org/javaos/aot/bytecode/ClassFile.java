package org.javaos.aot.bytecode;

import java.util.List;
import java.util.Optional;

/**
 * Parsed representation of a JVM {@code .class} file.
 */
public record ClassFile(
        int minorVersion,
        int majorVersion,
        String thisClassName,
        String superClassName,
        ConstantPool constantPool,
        List<FieldInfo> fields,
        List<MethodInfo> methods) {

    public Optional<MethodInfo> findMethod(String name, String descriptor) {
        return methods.stream()
                .filter(m -> m.name().equals(name) && m.descriptor().equals(descriptor))
                .findFirst();
    }

    public record FieldInfo(int accessFlags, String name, String descriptor) {
        public boolean isStatic() {
            return (accessFlags & 0x0008) != 0;
        }
    }

    public record MethodInfo(
            int accessFlags,
            String name,
            String descriptor,
            int maxStack,
            int maxLocals,
            byte[] codeBytes) {

        public boolean isStatic() {
            return (accessFlags & 0x0008) != 0;
        }
    }

    /**
     * Minimal typed wrapper around the parsed JVM constant pool.
     */
    public static final class ConstantPool {
        private final Entry[] entries;

        ConstantPool(Entry[] entries) {
            this.entries = entries;
        }

        public String getUtf8(int index) {
            Entry e = requireEntry(index);
            if (e instanceof Utf8 u) {
                return u.value();
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Utf8: " + e);
        }

        public String getClassName(int index) {
            Entry e = requireEntry(index);
            if (e instanceof ClassRef c) {
                return getUtf8(c.nameIndex());
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Class: " + e);
        }

        public String getString(int index) {
            Entry e = requireEntry(index);
            if (e instanceof StringRef s) {
                return getUtf8(s.stringIndex());
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not String: " + e);
        }

        public int getInteger(int index) {
            Entry e = requireEntry(index);
            if (e instanceof IntegerEntry i) {
                return i.value();
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Integer: " + e);
        }

        public long getLong(int index) {
            Entry e = requireEntry(index);
            if (e instanceof LongEntry l) {
                return l.value();
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Long: " + e);
        }

        public MemberRef resolveFieldRef(int index) {
            Entry e = requireEntry(index);
            if (e instanceof FieldRef f) {
                String owner = getClassName(f.classIndex());
                NameAndType nt = (NameAndType) requireEntry(f.nameAndTypeIndex());
                return new MemberRef(owner, getUtf8(nt.nameIndex()), getUtf8(nt.descriptorIndex()));
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Fieldref: " + e);
        }

        public MemberRef resolveMethodRef(int index) {
            Entry e = requireEntry(index);
            if (e instanceof MethodRef m) {
                String owner = getClassName(m.classIndex());
                NameAndType nt = (NameAndType) requireEntry(m.nameAndTypeIndex());
                return new MemberRef(owner, getUtf8(nt.nameIndex()), getUtf8(nt.descriptorIndex()));
            }
            throw new IllegalArgumentException("Constant pool #" + index + " is not Methodref: " + e);
        }

        public Entry getEntry(int index) {
            return requireEntry(index);
        }

        private Entry requireEntry(int index) {
            if (index <= 0 || index >= entries.length || entries[index] == null) {
                throw new IllegalArgumentException("Invalid constant pool index: " + index);
            }
            return entries[index];
        }
    }

    public record MemberRef(String owner, String name, String descriptor) {
    }

    public sealed interface Entry permits
            Utf8, IntegerEntry, FloatEntry, LongEntry, DoubleEntry,
            ClassRef, StringRef, FieldRef, MethodRef, InterfaceMethodRef,
            NameAndType, MethodHandle, MethodType, Dynamic, InvokeDynamic,
            ModuleEntry, PackageEntry {
    }

    public record Utf8(String value) implements Entry {}
    public record IntegerEntry(int value) implements Entry {}
    public record FloatEntry(float value) implements Entry {}
    public record LongEntry(long value) implements Entry {}
    public record DoubleEntry(double value) implements Entry {}
    public record ClassRef(int nameIndex) implements Entry {}
    public record StringRef(int stringIndex) implements Entry {}
    public record FieldRef(int classIndex, int nameAndTypeIndex) implements Entry {}
    public record MethodRef(int classIndex, int nameAndTypeIndex) implements Entry {}
    public record InterfaceMethodRef(int classIndex, int nameAndTypeIndex) implements Entry {}
    public record NameAndType(int nameIndex, int descriptorIndex) implements Entry {}
    public record MethodHandle(int refKind, int refIndex) implements Entry {}
    public record MethodType(int descriptorIndex) implements Entry {}
    public record Dynamic(int bootstrapMethodAttrIndex, int nameAndTypeIndex) implements Entry {}
    public record InvokeDynamic(int bootstrapMethodAttrIndex, int nameAndTypeIndex) implements Entry {}
    public record ModuleEntry(int nameIndex) implements Entry {}
    public record PackageEntry(int nameIndex) implements Entry {}
}
