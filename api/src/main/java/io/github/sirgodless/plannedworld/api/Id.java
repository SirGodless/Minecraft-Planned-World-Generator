package io.github.sirgodless.plannedworld.api;

import java.util.regex.Pattern;

/** Namespace und Name, zum Beispiel {@code plannedworld:river}. Reihenfolge: nach der Textform. */
public record Id(String namespace, String name) implements Comparable<Id> {

	private static final Pattern NS = Pattern.compile("[a-z0-9_.-]+");
	private static final Pattern NAME = Pattern.compile("[a-z0-9_./-]+");

	public Id {
		if (namespace == null || !NS.matcher(namespace).matches()) {
			throw new IllegalArgumentException("Ungueltiger Namespace: " + namespace);
		}
		if (name == null || !NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("Ungueltiger Name: " + name);
		}
	}

	public static Id parse(String text) {
		int i = text.indexOf(':');
		if (i <= 0 || i == text.length() - 1) {
			throw new IllegalArgumentException("Erwartet namespace:name, erhalten: " + text);
		}
		return new Id(text.substring(0, i), text.substring(i + 1));
	}

	@Override
	public int compareTo(Id o) {
		return toString().compareTo(o.toString());
	}

	@Override
	public String toString() {
		return namespace + ":" + name;
	}
}
