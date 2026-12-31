package org.javaos.jvmx.meta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.javaos.jvmx.object.ObjectHeader;

/**
 * Runtime metadata describing a JVM-X class, including inherited field offsets
 * and deterministic virtual dispatch (vtable) slots.
 */
public final class ClassMetadata {

    private final String internalName;
    private final ClassMetadata superClass;
    private final List<FieldMetadata> fields;
    private final Map<String, MethodMetadata> vtableBySignature;
    private final List<MethodMetadata> vtable;
    private final int totalFieldSlots;

    public ClassMetadata(
            String internalName,
            ClassMetadata superClass,
            List<FieldMetadata> declaredFields,
            List<MethodMetadata> declaredVirtualMethods) {
        this.internalName = Objects.requireNonNull(internalName, "internalName must not be null");
        this.superClass = superClass;

        int nextSlot = superClass == null ? 0 : superClass.totalFieldSlots;
        List<FieldMetadata> allFields = new ArrayList<>();
        if (superClass != null) {
            allFields.addAll(superClass.fields);
        }
        for (FieldMetadata declared : declaredFields) {
            int offset = ObjectHeader.fieldOffsetBytes(nextSlot);
            allFields.add(new FieldMetadata(declared.name(), declared.descriptor(), nextSlot, offset));
            nextSlot++;
        }
        this.fields = Collections.unmodifiableList(allFields);
        this.totalFieldSlots = nextSlot;

        Map<String, MethodMetadata> tableMap = new LinkedHashMap<>();
        List<MethodMetadata> slots = new ArrayList<>();
        if (superClass != null) {
            for (MethodMetadata inherited : superClass.vtable) {
                tableMap.put(inherited.signature(), inherited);
                slots.add(inherited);
            }
        }
        for (MethodMetadata method : declaredVirtualMethods) {
            String sig = method.signature();
            MethodMetadata existing = tableMap.get(sig);
            if (existing != null) {
                // Override keeps exact same vtable slot!
                MethodMetadata overridden = new MethodMetadata(
                        internalName, method.name(), method.descriptor(), existing.vtableSlot());
                tableMap.put(sig, overridden);
                slots.set(existing.vtableSlot(), overridden);
            } else {
                MethodMetadata added = new MethodMetadata(
                        internalName, method.name(), method.descriptor(), slots.size());
                tableMap.put(sig, added);
                slots.add(added);
            }
        }
        this.vtableBySignature = Collections.unmodifiableMap(tableMap);
        this.vtable = Collections.unmodifiableList(slots);
    }

    public String internalName() {
        return internalName;
    }

    public ClassMetadata superClass() {
        return superClass;
    }

    public List<FieldMetadata> fields() {
        return fields;
    }

    public List<MethodMetadata> vtable() {
        return vtable;
    }

    public int instanceSizeBytes() {
        return ObjectHeader.instanceSizeBytes(totalFieldSlots);
    }

    public FieldMetadata resolveField(String name, String descriptor) {
        for (int i = fields.size() - 1; i >= 0; i--) {
            FieldMetadata f = fields.get(i);
            if (f.name().equals(name) && f.descriptor().equals(descriptor)) {
                return f;
            }
        }
        throw new IllegalArgumentException("Field not found on " + internalName + ": " + name + ":" + descriptor);
    }

    public MethodMetadata resolveVirtualMethod(String name, String descriptor) {
        MethodMetadata m = vtableBySignature.get(name + descriptor);
        if (m == null) {
            throw new IllegalArgumentException("Virtual method not found on " + internalName + ": " + name + descriptor);
        }
        return m;
    }

    public boolean isAssignableTo(ClassMetadata target) {
        ClassMetadata cursor = this;
        while (cursor != null) {
            if (cursor.internalName.equals(target.internalName)) {
                return true;
            }
            cursor = cursor.superClass;
        }
        return false;
    }

    public record FieldMetadata(String name, String descriptor, int slotIndex, int byteOffset) {
    }

    public record MethodMetadata(String ownerInternalName, String name, String descriptor, int vtableSlot) {
        public String signature() {
            return name + descriptor;
        }
    }
}
