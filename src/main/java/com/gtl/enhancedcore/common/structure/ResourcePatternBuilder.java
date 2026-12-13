package com.gtl.enhancedcore.common.structure;

/** Marks builders whose compiled predicate rows are read-only after publication. */
public interface ResourcePatternBuilder {
    void enhanced$shareResourceRows();
}
