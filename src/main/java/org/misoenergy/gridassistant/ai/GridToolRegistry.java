package org.misoenergy.gridassistant.ai;

import java.util.Map;

public class GridToolRegistry {

    private final Map<String, ToolInvoker> tools;

    public GridToolRegistry(Map<String, ToolInvoker> tools) {
        this.tools = tools;
    }

    public ToolInvoker get(String name) {
        return tools.get(name);
    }

    public Map<String, ToolInvoker> getAll() {
        return tools;
    }

    public interface ToolInvoker {
        Object invoke(String args);
    }
}
