package com.selassies.table.controller;

import com.selassies.table.dto.TableRequest;
import com.selassies.table.dto.TableResponse;
import com.selassies.table.service.TableService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@Tag(name = "Tables", description = "The restaurant's tables.")
@RestController
@RequestMapping("/api/tables")
public class TableController {

    private final TableService service;

    public TableController(TableService service) { this.service = service; }

    @Operation(operationId = "listTables", summary = "List the tables")
    @ApiResponse(responseCode = "200", description = "All tables, by id")
    @GetMapping
    public List<TableResponse> list() { return service.list(); }

    @Operation(operationId = "getTable", summary = "Fetch one table")
    @ApiResponse(responseCode = "200", description = "The table")
    @ApiResponse(responseCode = "400", description = "`id` is not a number")
    @ApiResponse(responseCode = "404", description = "No such table (`NOT_FOUND`)")
    @GetMapping("/{id}")
    public TableResponse get(@PathVariable Long id) { return service.get(id); }

    @Operation(operationId = "createTable", summary = "Add a table")
    @ApiResponse(responseCode = "201", description = "Table created",
            headers = @Header(name = "Location", description = "URI of the new table",
                    schema = @Schema(type = "string", format = "uri")))
    @ApiResponse(responseCode = "400", description = "Invalid input, with `fields` saying which (`VALIDATION_FAILED`), "
            + "or a body that is not valid JSON (`MALFORMED_REQUEST`)")
    @PostMapping
    public ResponseEntity<TableResponse> create(@Valid @RequestBody TableRequest request) {
        TableResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(operationId = "updateTable", summary = "Change a table")
    @ApiResponse(responseCode = "200", description = "The updated table")
    @ApiResponse(responseCode = "400", description = "Invalid input, with `fields` saying which (`VALIDATION_FAILED`), "
            + "or a body that is not valid JSON (`MALFORMED_REQUEST`)")
    @ApiResponse(responseCode = "404", description = "No such table (`NOT_FOUND`)")
    @PutMapping("/{id}")
    public TableResponse update(@PathVariable Long id, @Valid @RequestBody TableRequest request) {
        return service.update(id, request);
    }

    @Operation(operationId = "deleteTable", summary = "Remove a table",
            description = "Reservations already made for the table are not changed.")
    @ApiResponse(responseCode = "204", description = "Table removed")
    @ApiResponse(responseCode = "400", description = "`id` is not a number")
    @ApiResponse(responseCode = "404", description = "No such table (`NOT_FOUND`)")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
