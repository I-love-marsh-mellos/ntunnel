package com.ilmm.tunnel.tui;

final class Field {
    final FieldKind kind;
    final String id;
    final String label;
    final String hint;
    final String[] options;
    int optionIndex;
    final TextInput input;

    static Field option(String id, String label, String hint, String[] options, int defaultIndex) {
        return new Field(FieldKind.OPTION, id, label, hint, options, defaultIndex, null);
    }

    static Field text(String id, String label, String hint, TextInput input) {
        return new Field(FieldKind.TEXT, id, label, hint, null, 0, input);
    }

    private Field(FieldKind kind, String id, String label, String hint, String[] options, int optionIndex, TextInput input) {
        this.kind = kind;
        this.id = id;
        this.label = label;
        this.hint = hint;
        this.options = options;
        this.optionIndex = optionIndex;
        this.input = input;
    }

    String optionValue() {
        return options[optionIndex];
    }
}