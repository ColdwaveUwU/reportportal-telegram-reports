package com.epam.reportportal.extension.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;

/**
 * The names that the server and the settings page must have in common. The tests of the page read the same file.
 */
public record Contract(JsonNode content) {

  public static Contract read() throws IOException {
    return new Contract(new ObjectMapper().readTree(Path.of("src/test/resources/contract.json").toFile()));
  }

  public String getName(String field) {
    return content.required(field).asText();
  }

  public List<String> getNames(String field) {
    return StreamSupport.stream(content.required(field).spliterator(), false).map(JsonNode::asText).toList();
  }
}
