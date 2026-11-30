package edu.gatech.cs3300.pantrypilot.shopping;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

// The column stores 'plan' or 'extra', not the enum name.
@Converter
public class LineSourceConverter implements AttributeConverter<LineSource, String> {

	@Override
	public String convertToDatabaseColumn(LineSource source) {
		return source == null ? null : source.code();
	}

	@Override
	public LineSource convertToEntityAttribute(String code) {
		return code == null ? null : LineSource.fromCode(code);
	}

}
