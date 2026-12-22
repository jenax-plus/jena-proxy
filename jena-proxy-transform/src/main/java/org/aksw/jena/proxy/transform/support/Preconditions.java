package org.aksw.jena.proxy.transform.support;

/** Minimal JDK-only stand-ins for the guava Preconditions methods used by copied code. */
public final class Preconditions {

	private Preconditions() {
	}

	public static void checkArgument(boolean expression, String errorMessageTemplate) {
		if (!expression) {
			throw new IllegalArgumentException(errorMessageTemplate);
		}
	}

	public static <T> T checkNotNull(T reference, String errorMessageTemplate) {
		if (reference == null) {
			throw new NullPointerException(errorMessageTemplate);
		}
		return reference;
	}
}
