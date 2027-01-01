package com.erg.ergspringboot.ams.web;

import static com.erg.ergspringboot.ams.web.AmsWeb.ok;
import static com.erg.ergspringboot.ams.web.AmsWeb.principal;

import com.erg.ergspringboot.ams.AmsFieldOperations;
import com.erg.ergspringboot.ams.AmsViews.Contract;
import com.erg.ergspringboot.ams.AmsViews.ContractInput;
import com.erg.ergspringboot.ams.AmsViews.Room;
import com.erg.ergspringboot.ams.AmsViews.RoomInput;
import com.erg.ergspringboot.ams.AmsViews.School;
import com.erg.ergspringboot.ams.authorization.AmsContractDelete;
import com.erg.ergspringboot.ams.authorization.AmsContractManage;
import com.erg.ergspringboot.ams.authorization.AmsContractRead;
import com.erg.ergspringboot.ams.authorization.AmsSiteDelete;
import com.erg.ergspringboot.ams.authorization.AmsSiteManage;
import com.erg.ergspringboot.ams.authorization.AmsSiteRead;
import com.erg.ergspringboot.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Schools with their asset figures, machine rooms, and contracts (with the scanned document on Google Drive). */
@RestController
@RequestMapping(AmsPaths.ROOT)
public class AmsSiteController {

    private final AmsFieldOperations ams;

    public AmsSiteController(AmsFieldOperations ams) {
        this.ams = ams;
    }

    @GetMapping("/schools")
    @AmsSiteRead
    public ApiResponse<List<School>> listSchools(HttpServletRequest request) {
        return ok("Schools loaded", ams.schools(principal()), request);
    }

    @GetMapping("/schools/{id}")
    @AmsSiteRead
    public ApiResponse<School> getSchool(@PathVariable String id, HttpServletRequest request) {
        return ok("School loaded", ams.school(principal(), id), request);
    }

    @GetMapping("/schools/{id}/rooms")
    @AmsSiteRead
    public ApiResponse<List<Room>> listRooms(@PathVariable String id, HttpServletRequest request) {
        return ok("Rooms loaded", ams.rooms(principal(), id), request);
    }

    @PostMapping("/schools/{id}/rooms")
    @AmsSiteManage
    public ApiResponse<Room> addMachineRoom(@PathVariable String id, @RequestBody RoomInput input, HttpServletRequest request) {
        return ok("Room created", ams.createRoom(principal(), id, input), request);
    }

    @GetMapping("/rooms/{id}")
    @AmsSiteRead
    public ApiResponse<Room> getRoom(@PathVariable String id, HttpServletRequest request) {
        return ok("Room loaded", ams.room(principal(), id), request);
    }

    @PatchMapping("/rooms/{id}")
    @AmsSiteManage
    public ApiResponse<Room> patchRoom(@PathVariable String id, @RequestBody RoomInput input, HttpServletRequest request) {
        return ok("Room updated", ams.patchRoom(principal(), id, input), request);
    }

    @DeleteMapping("/rooms/{id}")
    @AmsSiteDelete
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRoom(@PathVariable String id) {
        ams.deleteRoom(principal(), id);
    }

    @GetMapping("/contracts")
    @AmsContractRead
    public ApiResponse<List<Contract>> listContracts(HttpServletRequest request) {
        return ok("Contracts loaded", ams.contracts(principal()), request);
    }

    @GetMapping("/contracts/{id}")
    @AmsContractRead
    public ApiResponse<Contract> getContract(@PathVariable String id, HttpServletRequest request) {
        return ok("Contract loaded", ams.contract(principal(), id), request);
    }

    @PostMapping("/contracts")
    @AmsContractManage
    public ApiResponse<Contract> createContract(@RequestBody ContractInput input, HttpServletRequest request) {
        return ok("Contract created", ams.createContract(principal(), input), request);
    }

    @PatchMapping("/contracts/{id}")
    @AmsContractManage
    public ApiResponse<Contract> patchContract(@PathVariable String id, @RequestBody ContractInput input,
            HttpServletRequest request) {
        return ok("Contract updated", ams.patchContract(principal(), id, input), request);
    }

    @DeleteMapping("/contracts/{id}")
    @AmsContractDelete
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteContract(@PathVariable String id) {
        ams.deleteContract(principal(), id);
    }

    /** PDF, JPEG or PNG up to 10 MB, stored on Google Drive; 503 AMS_DRIVE_NOT_CONFIGURED until Drive is set up. */
    @PostMapping(value = "/contracts/{id}/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AmsContractManage
    public ApiResponse<Contract> attachContractDocument(@PathVariable String id, @RequestParam("file") MultipartFile file,
            HttpServletRequest request) {
        return ok("Document stored", ams.attachContractDocument(principal(), id, AmsWeb.bytes(file)), request);
    }
}
