package org.aksw.jena.proxy.transform.udf;

import java.util.function.BiFunction;

import org.aksw.jenax.model.shacl.domain.ShPrefixDeclaration;
import org.aksw.jenax.model.shacl.domain.ShPrefixMapping;
import org.aksw.jenax.model.udf.api.InverseDefinition;
import org.aksw.jenax.model.udf.api.UdfDefinition;
import org.aksw.jenax.model.udf.api.UserDefinedFunctionResource;
import org.apache.jena.enhanced.BuiltinPersonalities;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.enhanced.EnhNode;
import org.apache.jena.enhanced.Implementation;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.sys.JenaSubsystemLifecycle;

/**
 * Registers the hand-written resource views with Jena's enhancer so that
 * {@code resource.as(X.class)} works for the UDF/SH-prefix view interfaces.
 *
 * <p>Replaces upstream jenax's reprogen-based registration (byte-buddy code
 * generation). Discovered at startup via
 * {@code META-INF/services/org.apache.jena.sys.JenaSubsystemLifecycle}.</p>
 */
public class UdfViewsInit implements JenaSubsystemLifecycle {

	/** Minimal {@link Implementation} that constructs a view from node + graph. */
	static class ViewImplementation extends Implementation {
		private final BiFunction<? super Node, ? super EnhGraph, ? extends Resource> ctor;

		ViewImplementation(BiFunction<? super Node, ? super EnhGraph, ? extends Resource> ctor) {
			this.ctor = ctor;
		}

		@Override
		public EnhNode wrap(Node node, EnhGraph eg) {
			return (EnhNode) ctor.apply(node, eg);
		}

		@Override
		public boolean canWrap(Node node, EnhGraph eg) {
			return node.isURI() || node.isBlank();
		}
	}

	private static <T extends Resource> void register(Class<T> viewType,
			BiFunction<? super Node, ? super EnhGraph, ? extends T> ctor) {
		BuiltinPersonalities.model.add(viewType, new ViewImplementation(ctor));
	}

	public static void init() {
		register(UserDefinedFunctionResource.class, UserDefinedFunctionResourceImpl::new);
		register(UdfDefinition.class, UdfDefinitionImpl::new);
		register(InverseDefinition.class, InverseDefinitionImpl::new);
		register(ShPrefixMapping.class, ShPrefixMappingImpl::new);
		register(ShPrefixDeclaration.class, ShPrefixDeclarationImpl::new);
	}

	@Override
	public void start() {
		init();
	}

	@Override
	public void stop() {
	}
}
