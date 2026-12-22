package org.aksw.jena.proxy.transform.udf;

import java.util.List;
import java.util.Set;

import org.aksw.jenax.model.shacl.domain.ShHasPrefixes;
import org.aksw.jenax.model.shacl.domain.ShPrefixMapping;
import org.aksw.jenax.model.shacl.domain.ShTerms;
import org.aksw.jenax.model.udf.api.InverseDefinition;
import org.aksw.jenax.model.udf.api.UdfDefinition;
import org.aksw.jenax.model.udf.api.UserDefinedFunctionResource;
import org.aksw.jenax.norse.term.udf.NorseTermsUdf;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.Resource;

/** Hand-written view for {@link UdfDefinition} (replaces reprogen proxy). */
public class UdfDefinitionImpl extends AbstractResourceView implements UdfDefinition {

	public UdfDefinitionImpl(Node node, EnhGraph eg) {
		super(node, eg);
	}

	private Property pExpr() {
		return prop(NorseTermsUdf.expr);
	}

	private Property pParams() {
		return prop(NorseTermsUdf.params);
	}

	private Property pProfiles() {
		return prop(NorseTermsUdf.profile);
	}

	private Property pInverses() {
		return prop(NorseTermsUdf.inverse);
	}

	private Property pAliasFor() {
		return prop(NorseTermsUdf.aliasFor);
	}

	private Property pMapsToPropertyFunction() {
		return prop(NorseTermsUdf.mapsToPropertyFunction);
	}

	private Property pShPrefixes() {
		return prop(ShTerms.prefixes);
	}

	@Override
	public String getExpr() {
		return getSingleString(pExpr());
	}

	@Override
	public List<String> getParams() {
		return getStringList(pParams());
	}

	@Override
	public Set<Resource> getProfiles() {
		return getResourceSet(pProfiles(), Resource.class);
	}

	@Override
	public Set<InverseDefinition> getInverses() {
		return getResourceSet(pInverses(), InverseDefinition.class);
	}

	@Override
	public UserDefinedFunctionResource getAliasFor() {
		return getSingleResource(pAliasFor(), UserDefinedFunctionResource.class);
	}

	@SuppressWarnings("unchecked")
	@Override
	public UdfDefinition setAliasFor(Resource r) {
		setSingle(pAliasFor(), r);
		return (UdfDefinition) this;
	}

	@Override
	public Boolean mapsToPropertyFunction() {
		return getOptionalBoolean(pMapsToPropertyFunction());
	}

	@Override
	public Set<ShPrefixMapping> getPrefixes() {
		return getResourceSet(pShPrefixes(), ShPrefixMapping.class);
	}
}
