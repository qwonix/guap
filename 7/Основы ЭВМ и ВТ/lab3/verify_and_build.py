from pathlib import Path
import json, random, struct

OUT = Path(r'D:\GUAP\guap\7\Основы ЭВМ и ВТ\lab3')
OUT.mkdir(exist_ok=True)
MASK = 0xffffffff
START, DATA, PTR, RESULT = 21, 111, 128, 161
rows = []
labels = {}
fixups = []
pc = START

def emit(asm, code, comment='', label=None, branch=None):
    global pc
    if label:
        labels[label] = pc
    b = bytearray.fromhex(code)
    rows.append(dict(addr=pc, asm=asm, code=b, comment=comment))
    if branch:
        fixups.append((len(rows)-1, branch))
    pc += len(b)

emit('MOVL #111,R8', 'D0 8F 6F 00 00 00 58', 'Указатель исходных данных')
emit('MOVL #128,R9', 'D0 8F 80 00 00 00 59', 'База таблицы адресов результатов')
emit('MOVL (R8)+,R0', 'D0 88 50', 'X; R8 увеличивается на 4')
emit('MOVL (R8)+,R1', 'D0 88 51', 'Y; R8 увеличивается на 4')
emit('TSTL R1', 'D5 51', 'Проверка знака Y')
emit('BGEQ INIT', '18 00', 'При Y >= 0 пропустить смену знаков', branch='INIT')
emit('MNEGL R0,R0', 'CE 50 50', 'X := -X')
emit('MNEGL R1,R1', 'CE 51 51', 'Y := -Y')
emit('CLRL R2', 'D4 52', 'S := 0', label='INIT')
emit('MOVL R0,R3', 'D0 50 53', 'M := X')
emit('MOVL R1,R4', 'D0 51 54', 'Q := Y')
emit('CLRL R5', 'D4 55', 'i := 0')
emit('CMPL R5,#9', 'D1 55 09', 'Сравнение i с 9', label='LOOP')
emit('BGEQ FINISH', '18 00', 'Выход при i >= 9', branch='FINISH')
emit('BITL #1,R4', 'D3 01 54', 'Проверка Q0')
emit('BEQL SHIFT', '13 00', 'При Q0 = 0 пропустить сложение', branch='SHIFT')
emit('ADDL2 R3,R2', 'C0 53 52', 'S := S + M')
emit('ASHL #1,R3,R3', '78 01 53 53', 'M := M << 1', label='SHIFT')
emit('ASHL #-1,R4,R4', '78 8F FF 54 54', 'Q := Q >> 1; Q неотрицателен')
emit('INCL R5', 'D6 55', 'i := i + 1')
emit('BRB LOOP', '11 00', 'Следующая итерация', branch='LOOP')
emit('MOVL R2,R6', 'D0 52 56', 'P := S', label='FINISH')
emit('MOVL R6,R7', 'D0 56 57', 'Копирование P для дополнительной функции')
emit('BICL2 #-8,R7', 'CA 8F F8 FF FF FF 57', 'R := R7 AND 7')
emit('MOVL R6,@0(R9)', 'D0 56 B9 00', 'P в память через указатель по адресу R9')
emit('MOVL R7,@4(R9)', 'D0 57 B9 04', 'R в память через указатель по адресу R9+4')
emit('HALT', '00', 'Останов')
for i, label in fixups:
    row = rows[i]
    delta = labels[label] - (row['addr'] + len(row['code']))
    assert -128 <= delta <= 127
    row['code'][-1] = delta & 255
assert pc <= DATA, (pc, DATA)
assert pc == 109

def memory(x, y):
    m = bytearray(2048)
    for row in rows:
        a = row['addr']
        m[a:a+len(row['code'])] = row['code']
    struct.pack_into('<II', m, DATA, x & MASK, y & MASK)
    struct.pack_into('<II', m, PTR, RESULT, RESULT+4)
    return m

def signed(v, bits=32):
    return v - (1 << bits) if v & (1 << (bits-1)) else v

class Machine:
    """Independent decoder of the VAX instructions used by this program.

    This checker does not invoke VAXsim and is not a replacement for checking it.
    """
    def __init__(self, x, y):
        self.mem = memory(x,y)
        self.reg = [0]*16
        self.reg[15] = START
        self.flags = [0,0,0,0]  # N Z V C
        self.trace = []
        self.halted = False

    def byte(self):
        p = self.reg[15]
        self.reg[15] += 1
        return self.mem[p]

    def long(self, addr):
        return int.from_bytes(self.mem[addr:addr+4], 'little')

    def operand(self, size=4):
        spec = self.byte()
        if spec < 64:
            return ('lit', spec)
        mode, r = spec >> 4, spec & 15
        if mode == 5:
            return ('reg',r)
        if mode == 8:
            addr = self.reg[r]
            self.reg[r] += size
            return ('mem',addr)
        if mode == 11:
            delta = signed(self.byte(), 8)
            return ('mem',self.long(self.reg[r]+delta))
        raise ValueError(f'Unsupported specifier {spec:02X}')

    def read(self, op, size=4):
        kind, v = op
        if kind == 'lit':
            return v
        if kind == 'reg':
            return self.reg[v] & ((1 << (8*size))-1)
        return int.from_bytes(self.mem[v:v+size], 'little')

    def write(self, op, value):
        kind, v = op
        value &= MASK
        if kind == 'reg':
            self.reg[v] = value
        elif kind == 'mem':
            self.mem[v:v+4] = value.to_bytes(4,'little')
        else:
            raise ValueError('Cannot write literal')

    def nz(self, v, overflow=0, carry=None):
        self.flags[:3] = [int(signed(v & MASK) < 0), int((v & MASK) == 0), int(overflow)]
        if carry is not None:
            self.flags[3] = int(carry)

    def step(self):
        a = self.reg[15]
        op = self.byte()
        if op == 0:
            self.halted = True
        elif op in (0x11,0x18,0x13):
            delta = signed(self.byte(),8)
            n,z,v,c = self.flags
            take = op == 0x11 or (op == 0x18 and n == v) or (op == 0x13 and z == 1)
            if take:
                self.reg[15] += delta
        elif op in (0xD4,0xD5,0xD6):
            dst = self.operand()
            old = self.read(dst)
            if op == 0xD4:
                self.write(dst,0)
                self.nz(0)
            elif op == 0xD5:
                self.nz(old,carry=0)
            else:
                result = old+1
                self.write(dst,result)
                self.nz(result,old == 0x7fffffff,result > MASK)
        elif op == 0x78:
            count = signed(self.read(self.operand(1),1),8)
            src = self.read(self.operand())
            dst = self.operand()
            result = signed(src) << count if count >= 0 else signed(src) >> -count
            self.write(dst,result)
            self.nz(result, not (-2**31 <= result < 2**31), 0)
        else:
            srcop = self.operand()
            src = self.read(srcop)
            dst = self.operand()
            old = self.read(dst)
            if op == 0xD0:
                self.write(dst,src)
                self.nz(src)
            elif op == 0xCE:
                result = (-src) & MASK
                self.write(dst,result)
                self.nz(result,src == 0x80000000,result != 0)
            elif op == 0xD1:
                self.flags = [int(signed(src)<signed(old)),int(src==old),0,int(src<old)]
            elif op == 0xD3:
                self.nz(src & old)
            elif op == 0xC0:
                result = src+old
                self.write(dst,result)
                self.nz(result,not(-2**31 <= signed(src)+signed(old) < 2**31),result>MASK)
            elif op == 0xCA:
                result = old & (~src & MASK)
                self.write(dst,result)
                self.nz(result)
            else:
                raise ValueError(f'Unsupported opcode {op:02X} at {a:X}')
        self.trace.append(dict(step=len(self.trace)+1,addr=a,pc=self.reg[15],
                               registers=list(self.reg),flags=list(self.flags)))

    def run(self):
        while not self.halted:
            assert len(self.trace)<200
            self.step()
        return self

WINDOWS = '''[Windows]
MemoryEditor.Opened=1
MemoryEditor.Left=0
MemoryEditor.Top=85
MemoryEditor.Width=600
MemoryEditor.Height=605
RegsEditor.Opened=1
RegsEditor.Left=600
RegsEditor.Top=85
RegsEditor.Width=263
RegsEditor.Height=304
MsgsEditor.Opened=1
MsgsForm.Left=600
MsgsForm.Top=390
MsgsForm.Width=600
MsgsForm.Height=300
VarsEditor.Opened=0
'''

def write_v11(name,x,y):
    m = memory(x,y)
    content = ('[Processor settings]\nMemory size=2048\n'
               'Max commands before interruption=1048576\nGenerate messages=1\n'
               '[Registers]\nPSL=00000000\n' +
               ''.join(f'R{i:X}=00000000\n' for i in range(15)) +
               f'RF={START:08X}\n[Memory]\n')
    for a in range(0,176,16):
        content += f'0x{a:08X}=' + m[a:a+16].hex(' ').upper() + ' \n'
    (OUT/name).write_text(content+WINDOWS,encoding='ascii')

cases = [(13,-7),(-25,-6),(21,13),(-18,5),(31,-9)]
results = []
for i,(x,y) in enumerate(cases,1):
    write_v11('lab3.v11' if i==1 else f'case{i}.v11',x,y)
    machine = Machine(x,y).run()
    p,r = signed(machine.long(RESULT)),machine.long(RESULT+4)
    assert (p,r) == (x*y,(x*y)&7)
    assert (machine.reg[6],machine.reg[7]) == ((x*y)&MASK,(x*y)&7)
    assert machine.reg[5] == 9 and machine.reg[4] == 0
    assert machine.reg[8] == DATA+8 and machine.reg[9] == PTR
    assert machine.mem[START:pc] == memory(x,y)[START:pc]
    assert machine.mem[DATA:DATA+8] == memory(x,y)[DATA:DATA+8]
    results.append(dict(x=x,y=y,p=p,r=r,steps=len(machine.trace)))
main = Machine(13,-7).run()
checks = {(x,y) for x in [-512,-511,-256,-1,0,1,255,511]
          for y in [-511,-256,-1,0,1,255,511]}
random.seed(11)
checks.update((random.randint(-512,511),random.randint(-511,511)) for _ in range(200))
for x,y in checks:
    m = Machine(x,y).run()
    assert signed(m.long(RESULT)) == x*y
    assert m.long(RESULT+4) == (x*y)&7
    assert m.mem[START:pc] == memory(x,y)[START:pc]
    assert m.mem[DATA:DATA+8] == memory(x,y)[DATA:DATA+8]
    assert m.mem[PTR:PTR+8] == memory(x,y)[PTR:PTR+8]
payload = dict(start=START,end_exclusive=pc,labels=labels,results=results,
               additional_checks=len(checks),main_trace=main.trace,
               code=[{**r,'code':r['code'].hex(' ').upper()} for r in rows])
(OUT/'verification.json').write_text(json.dumps(payload,ensure_ascii=False,indent=2),encoding='utf-8')
(OUT/'lab3.bin').write_bytes(memory(13,-7)[START:pc])
source = '; VAXsim mnemonic source; journal 11, algorithm 12, function 2\n'
source += '; Decimal immediates. Placement and exact bytes: lab.md.\n'
source += '; This file documents manual translation; open lab3.v11 in VAXsim.\n'
for row in rows:
    for label,a in labels.items():
        if a == row['addr']:
            source += label + ':\n'
    source += f"        {row['asm']:<23} ; {row['addr']:04X}: {row['code'].hex(' ').upper()}\n"
(OUT/'lab3.asm').write_text(source,encoding='ascii')
print(json.dumps({k:payload[k] for k in ['start','end_exclusive','labels','results','additional_checks']},ensure_ascii=False,indent=2))
