package com.ilmm.tunnel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ArgParser {

    private final Map<String, String> flags = new HashMap<>();
    private final List<String> positional = new ArrayList<>();

    public ArgParser(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--")) {
                String[] split = arg.substring(2).split("=", 2);
                if (split.length == 2) {
                    flags.put(split[0], split[1]);
                } else if (i + 1 < args.length && !args[i + 1].startsWith("-")) {
                    flags.put(split[0], args[++i]);
                } else {
                    flags.put(split[0], "true");
                }
            } else if (arg.startsWith("-")) {
                String flag = arg.substring(1);
                if (i + 1 < args.length && !args[i + 1].startsWith("-")) {
                    flags.put(flag, args[++i]);
                } else {
                    flags.put(flag, "true");
                }
            } else {
                positional.add(arg);
            }
        }
    }

    public String getFlag(String name) {
        return flags.get(name);
    }

    public String getFlag(String name, String def) {
        String s = flags.get(name);
        return s == null ? def : s;
    }

    public boolean hasFlag(String name) {
        return flags.containsKey(name);
    }

    public List<String> getPositionalArgs() {
        return positional;
    }

    public Map<String, String> getKV() {
        return flags;
    }

    @Override
    public String toString() {
        return flags.toString();
    }
}