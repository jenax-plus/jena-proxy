package org.aksw.jena.proxy.transform.udf;

import org.aksw.jenax.model.udf.api.InverseDefinition;
import org.aksw.jenax.model.udf.api.UserDefinedFunctionResource;
import org.aksw.jenax.norse.term.udf.NorseTermsUdf;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;

/** Hand-written view for {@link InverseDefinition} (replaces reprogen proxy). */
public class InverseDefinitionImpl extends AbstractResourceView implements InverseDefinition {

	public InverseDefinitionImpl(Node node, EnhGraph eg) {
		super(node, eg);
	}

	private Property pParam() {
		return prop(NorseTermsUdf.ofParam);
	}

	private Property pFunction() {
		return prop(NorseTermsUdf.ofFunction);
	}

	@Override
	public String getParam() {
		return getSingleString(pParam());
	}

	@Override
	public InverseDefinition setParam(String param) {
		setStringProperty(pParam(), param);
		return this;
	}

	@Override
	public UserDefinedFunctionResource getFunction() {
		return getSingleResource(pFunction(), UserDefinedFunctionResource.class);
	}

	@SuppressWarnings("unchecked")
	@Override
	public InverseDefinition setFunction(Resource fn) {
		setSingle(pFunction(), fn);
		return (InverseDefinition) this;
	}
}
