package com.nosm.elearning.ariadne.runtime;

import java.util.List;

public record NodeView(int nodeId, String label, String title, String content,
                       boolean terminal, List<OptionLink> links, List<AriadneAsset> assets) {}
