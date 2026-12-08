package com.roblocraft.luau.ast;

import java.util.ArrayList;
import java.util.List;

public final class ParseResult {
    public static final String kParseNameError = "%error-id%";

    public Ast.AstStatBlock root;
    public int lines;
    public List<HotComment> hotcomments = new ArrayList<>();
    public List<ParseError> errors = new ArrayList<>();
    public List<Comment> commentLocations = new ArrayList<>();

    public ParseResult(
        Ast.AstStatBlock root,
        int lines,
        List<HotComment> hotcomments,
        List<ParseError> errors,
        List<Comment> commentLocations
    ) {
        this.root = root;
        this.lines = lines;
        this.hotcomments = hotcomments;
        this.errors = errors;
        this.commentLocations = commentLocations;
    }
}

final class ParseNodeResult<Node> {
    Node root;
    int lines;
    List<HotComment> hotcomments = new ArrayList<>();
    List<ParseError> errors = new ArrayList<>();
    List<Comment> commentLocations = new ArrayList<>();

    ParseNodeResult(Node root, int lines, List<HotComment> hotcomments, List<ParseError> errors, List<Comment> commentLocations) {
        this.root = root;
        this.lines = lines;
        this.hotcomments = hotcomments;
        this.errors = errors;
        this.commentLocations = commentLocations;
    }
}
