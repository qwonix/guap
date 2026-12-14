; VAXsim mnemonic source; journal 11, algorithm 12, function 2
; Decimal immediates. Placement and exact bytes: lab.md.
; This file documents manual translation; open lab3.v11 in VAXsim.
        MOVL #111,R8            ; 0015: D0 8F 6F 00 00 00 58
        MOVL #128,R9            ; 001C: D0 8F 80 00 00 00 59
        MOVL (R8)+,R0           ; 0023: D0 88 50
        MOVL (R8)+,R1           ; 0026: D0 88 51
        TSTL R1                 ; 0029: D5 51
        BGEQ INIT               ; 002B: 18 06
        MNEGL R0,R0             ; 002D: CE 50 50
        MNEGL R1,R1             ; 0030: CE 51 51
INIT:
        CLRL R2                 ; 0033: D4 52
        MOVL R0,R3              ; 0035: D0 50 53
        MOVL R1,R4              ; 0038: D0 51 54
        CLRL R5                 ; 003B: D4 55
LOOP:
        CMPL R5,#9              ; 003D: D1 55 09
        BGEQ FINISH             ; 0040: 18 15
        BITL #1,R4              ; 0042: D3 01 54
        BEQL SHIFT              ; 0045: 13 03
        ADDL2 R3,R2             ; 0047: C0 53 52
SHIFT:
        ASHL #1,R3,R3           ; 004A: 78 01 53 53
        ASHL #-1,R4,R4          ; 004E: 78 8F FF 54 54
        INCL R5                 ; 0053: D6 55
        BRB LOOP                ; 0055: 11 E6
FINISH:
        MOVL R2,R6              ; 0057: D0 52 56
        MOVL R6,R7              ; 005A: D0 56 57
        BICL2 #-8,R7            ; 005D: CA 8F F8 FF FF FF 57
        MOVL R6,@0(R9)          ; 0064: D0 56 B9 00
        MOVL R7,@4(R9)          ; 0068: D0 57 B9 04
        HALT                    ; 006C: 00
