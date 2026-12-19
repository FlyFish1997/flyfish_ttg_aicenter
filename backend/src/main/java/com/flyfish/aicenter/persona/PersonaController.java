package com.flyfish.aicenter.persona;

import com.flyfish.aicenter.common.ApiResponse;
import com.flyfish.aicenter.common.PageResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人格库管理接口。全部接口都要求管理员令牌。
 */
@RestController
@RequestMapping("/api/personas")
public class PersonaController {

    private final PersonaService personaService;

    public PersonaController(PersonaService personaService) {
        this.personaService = personaService;
    }

    @GetMapping
    public ApiResponse<PageResult<PersonaDtos.PersonaView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ApiResponse.ok(personaService.list(keyword, page, size));
    }

    @GetMapping("/{personaId}")
    public ApiResponse<PersonaDtos.PersonaView> get(@PathVariable String personaId) {
        return ApiResponse.ok(personaService.get(personaId));
    }

    @PostMapping
    public ApiResponse<PersonaDtos.PersonaView> create(@Valid @RequestBody PersonaDtos.PersonaRequest request) {
        return ApiResponse.ok(personaService.create(request));
    }

    @PutMapping("/{personaId}")
    public ApiResponse<PersonaDtos.PersonaView> update(@PathVariable String personaId,
                                                       @Valid @RequestBody PersonaDtos.PersonaRequest request) {
        return ApiResponse.ok(personaService.update(personaId, request));
    }

    @DeleteMapping("/{personaId}")
    public ApiResponse<Void> delete(@PathVariable String personaId) {
        personaService.delete(personaId);
        return ApiResponse.ok();
    }
}
