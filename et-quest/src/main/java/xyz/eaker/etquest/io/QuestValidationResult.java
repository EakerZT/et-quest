package xyz.eaker.etquest.io;

import java.util.List;

public record QuestValidationResult(List<Issue> issues) {
    public enum Severity {
        ERROR,
        WARNING
    }

    public record Issue(Severity severity, String code, String targetId, String message) {
        public static Issue error(String code, String targetId, String message) {
            return new Issue(Severity.ERROR, code, targetId, message);
        }

        public static Issue warning(String code, String targetId, String message) {
            return new Issue(Severity.WARNING, code, targetId, message);
        }
    }

    public boolean hasErrors() {
        return issues.stream().anyMatch(i -> i.severity() == Severity.ERROR);
    }

    public List<Issue> errors() {
        return issues.stream().filter(i -> i.severity() == Severity.ERROR).toList();
    }

    public List<Issue> warnings() {
        return issues.stream().filter(i -> i.severity() == Severity.WARNING).toList();
    }
}
