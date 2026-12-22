package org.aksw.jena.proxy.transform.udf;

import java.util.List;
import java.util.Set;

import org.aksw.jenax.model.udf.api.UdfDefinition;
import org.aksw.jenax.model.udf.api.UserDefinedFunctionResource;
import org.aksw.jenax.norse.term.udf.NorseTermsUdf;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;

/** Hand-written view for {@link UserDefinedFunctionResource} (replaces reprogen proxy). */
public class UserDefinedFunctionResourceImpl extends AbstractResourceView implements UserDefinedFunctionResource {

	public UserDefinedFunctionResourceImpl(Node node, EnhGraph eg) {
		super(node, eg);
	}

	private Property pSimpleDefinition() {
		return prop(NorseTermsUdf.simpleDefinition);
	}

	private Property pDefinitions() {
		return prop(NorseTermsUdf.definition);
	}

	@Override
	public List<String> getSimpleDefinition() {
		return getStringList(pSimpleDefinition());
	}

	@Override
	public Set<UdfDefinition> getDefinitions() {
		return getResourceSet(pDefinitions(), UdfDefinition.class);
	}
}
