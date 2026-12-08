package com.roblocraft.luau.ast;

import java.util.List;

public class ParseErrors extends RuntimeException {
    private final List<ParseError> errors;

    public ParseErrors(List<ParseError> errors) {
        super(errors.size() == 1 ? errors.get(0).what() : errors.size() + " parse errors");
        if (errors.isEmpty()) {
            throw new IllegalStateException();
        }
        this.errors = errors;
    }

    public String what() {
        return getMessage();
    }

    public List<ParseError> getErrors() {
        return errors;
    }
}
