package com.lecturesignplatform.venue.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 选座入参。
 */
@Data
public class SeatClaimDTO {

    /** 目标座位号，如 A1 */
    @NotBlank(message = "请选择座位")
    @Size(max = 10, message = "座位号过长")
    private String seatNo;
}
