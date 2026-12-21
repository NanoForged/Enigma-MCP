# Enigma MCP server

The server indexes a Java JAR, loads its mappings and exposes search, decompilation and editing tools to an MCP client.

## Start with stdio

From the repository root, run `./gradlew :enigma-mcp:shadowJar` with JDK 21. For clients that use `mcpServers`, replace the three absolute paths in this example. Use the JAR whose class and member names match the source namespace of your mappings.

```json
{
  "mcpServers": {
    "enigma": {
      "command": "java",
      "args": [
        "-jar", "/work/Enigma-MCP/enigma-mcp/build/libs/enigma-mcp-4.0.2-nf.1-all.jar",
        "--jar", "/work/project/input.jar",
        "--mapping", "/work/project/mappings",
        "--mapping-format", "ENIGMA_DIRECTORY"
      ]
    }
  }
}
```

For a new mapping project, omit both `--mapping` and `--mapping-format`. Use `--library` for each dependency JAR. Add `--port 8080` to select streamable HTTP at `http://localhost:8080/mcp`. Run the standalone JAR with `--help` for all options.

## Edit and save

1. Check the loaded JAR and mappings with `get_enigma_info`. Locate the declaration with `search_entry` or `find_unmapped`.
2. Inspect it with `get_entry`, `list_members`, `find_reference`, `find_inheritance` or `decompile`.
3. Use `edit_mapping` for one change or `multi_edit_mapping` for an array of `actions`. Supply a descriptor to identify an overloaded method. An edit with all three fields `new_name`, `javadoc` and `access` omitted clears that mapping.
4. Call `save` with `{}` to update the loaded mapping. Use `reload_mapping` after saving to verify the result. Reloading replaces the in-memory edits with the contents on disk.

For example, these arguments to `edit_mapping` rename a field using its stable ID.

```json
{
  "entry_description": "field field_290@p/class_35 Ljava/lang/String;",
  "new_name": "sampleName"
}
```

To export a complete copy, call `save` with a different path and a lowercase format. Create the destination directory first when using `enigma_directory`. Edits remain pending for the original mapping.

```json
{ "path": "/work/project/review", "format": "enigma_directory" }
```
