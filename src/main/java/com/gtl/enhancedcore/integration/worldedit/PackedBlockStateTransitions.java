package com.gtl.enhancedcore.integration.worldedit;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** A block type's complete state product needs one canonical array, not a table at every state. */
public final class PackedBlockStateTransitions {
    private static final int MIN_STATES = 16;

    private PackedBlockStateTransitions() {}

    public interface IndexedState {
        void enhancedcore$setTransitionIndex(Layout layout, int index);
    }

    public static boolean install(Map<? extends Map<?, ?>, ?> canonical) {
        if (canonical.size() < MIN_STATES) return false;
        var digits = new LinkedHashMap<Object, Object2IntOpenHashMap<Object>>();
        for (var property : canonical.keySet().iterator().next().keySet()) {
            var indices = new Object2IntOpenHashMap<>();
            indices.defaultReturnValue(-1);
            digits.put(property, indices);
        }
        for (var key : canonical.keySet()) {
            if (key.size() != digits.size()) return false;
            for (var entry : key.entrySet()) {
                var indices = digits.get(entry.getKey());
                if (indices == null) return false;
                indices.putIfAbsent(entry.getValue(), indices.size());
            }
        }
        var axes = new HashMap<Object, Axis>(digits.size());
        int stride = 1;
        for (var entry : digits.entrySet()) {
            var indices = entry.getValue();
            if (indices.size() > canonical.size() / stride) return false;
            axes.put(entry.getKey(), new Axis(indices, stride));
            stride *= indices.size();
        }
        if (stride != canonical.size()) return false;

        var states = new IndexedState[stride];
        for (var entry : canonical.entrySet()) {
            int index = 0;
            for (var value : entry.getKey().entrySet()) {
                var axis = axes.get(value.getKey());
                index += axis.indices().getInt(value.getValue()) * axis.stride();
            }
            // A duplicate index means this is not a complete Cartesian product. Use native tables.
            if (states[index] != null || !(entry.getValue() instanceof IndexedState state)) return false;
            states[index] = state;
        }
        var layout = new Layout(Map.copyOf(axes), states);
        for (int i = 0; i < states.length; i++) states[i].enhancedcore$setTransitionIndex(layout, i);
        return true;
    }

    public static final class Layout {
        private final Map<Object, Axis> axes;
        private final IndexedState[] states;

        private Layout(Map<Object, Axis> axes, IndexedState[] states) {
            this.axes = axes;
            this.states = states;
        }

        /** Null means no transition; the native with() returns the original state. */
        public Object transition(int index, Object property, Object value) {
            if (property == null || value == null) return null;
            var axis = axes.get(property);
            if (axis == null) return null;
            int digit = axis.indices().getInt(value);
            if (digit < 0) return null;
            int currentDigit = (index / axis.stride()) % axis.indices().size();
            return states[index + (digit - currentDigit) * axis.stride()];
        }
    }

    private record Axis(Object2IntOpenHashMap<Object> indices, int stride) {}
}
