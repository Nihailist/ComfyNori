# -*- coding: utf-8 -*-
"""极简纯标准库 QR Code SVG 生成器（Byte Mode, ECC Level L, Version 1..10）

用于 /connect 页面离线渲染手机扫码连接二维码，零外部依赖、零 CDN。
"""

# GF(256) 指数与对数表（多项式 0x11d）
_EXP = [0] * 512
_LOG = [0] * 256
_x = 1
for _i in range(255):
    _EXP[_i] = _x
    _LOG[_x] = _i
    _x <<= 1
    if _x & 0x100:
        _x ^= 0x11D
for _i in range(255, 512):
    _EXP[_i] = _EXP[_i - 255]


def _gf_mul(a, b):
    if a == 0 or b == 0:
        return 0
    return _EXP[_LOG[a] + _LOG[b]]


def _rs_gen_poly(degree):
    poly = [1]
    for i in range(degree):
        nxt = [0] * (len(poly) + 1)
        f = _EXP[i]
        for j, c in enumerate(poly):
            nxt[j] ^= c
            nxt[j + 1] ^= _gf_mul(c, f)
        poly = nxt
    return poly


def _rs_remainder(data, degree):
    gen = _rs_gen_poly(degree)
    rem = [0] * degree
    for b in data:
        factor = b ^ rem[0]
        rem = rem[1:] + [0]
        if factor:
            for i in range(degree):
                rem[i] ^= _gf_mul(gen[i + 1], factor)
    return rem


# Version 1..10, ECC Level L: (total_data_cw, ec_cw_per_block, blocks_g1, dc_g1, blocks_g2, dc_g2, align_pos)
_VER_SPEC = {
    1:  (19,  7,  1, 19, 0,  0, []),
    2:  (34,  10, 1, 34, 0,  0, [6, 18]),
    3:  (55,  15, 1, 55, 0,  0, [6, 22]),
    4:  (80,  20, 1, 80, 0,  0, [6, 26]),
    5:  (108, 26, 1, 108, 0, 0, [6, 30]),
    6:  (136, 18, 2, 68, 0,  0, [6, 34]),
    7:  (156, 20, 2, 78, 0,  0, [6, 22, 38]),
    8:  (194, 24, 2, 97, 0,  0, [6, 24, 42]),
    9:  (232, 30, 2, 116, 0, 0, [6, 26, 46]),
    10: (274, 18, 2, 68, 2, 69, [6, 28, 50]),
}

# Version 7..10 的 18-bit 版本信息
_VER_BITS = {
    7: 0x07C94,
    8: 0x085BC,
    9: 0x09A99,
    10: 0x0A4D3,
}


def _choose_version(n_bytes):
    for ver in range(1, 11):
        cap = _VER_SPEC[ver][0]
        overhead_bits = 4 + (8 if ver <= 9 else 16)
        if overhead_bits + n_bytes * 8 <= cap * 8:
            return ver
    raise ValueError("QR payload too long (%d bytes)" % n_bytes)


def _encode_codewords(payload_bytes, ver):
    total_dc, ec_per_blk, b1, d1, b2, d2, _ = _VER_SPEC[ver]
    bits = []

    def push(val, width):
        for i in range(width - 1, -1, -1):
            bits.append((val >> i) & 1)

    push(0b0100, 4)  # Byte mode
    push(len(payload_bytes), 8 if ver <= 9 else 16)
    for b in payload_bytes:
        push(b, 8)

    cap_bits = total_dc * 8
    term = min(4, cap_bits - len(bits))
    push(0, term)
    while len(bits) % 8:
        bits.append(0)

    cw = []
    for i in range(0, len(bits), 8):
        v = 0
        for j in range(8):
            v = (v << 1) | bits[i + j]
        cw.append(v)

    pad = (0xEC, 0x11)
    pi = 0
    while len(cw) < total_dc:
        cw.append(pad[pi])
        pi ^= 1

    # 分块并生成 Reed-Solomon 纠错码，再交织
    data_blocks = []
    ec_blocks = []
    pos = 0
    for count, size in ((b1, d1), (b2, d2)):
        for _ in range(count):
            blk = cw[pos:pos + size]
            pos += size
            data_blocks.append(blk)
            ec_blocks.append(_rs_remainder(blk, ec_per_blk))

    out = []
    max_d = max(len(b) for b in data_blocks)
    for i in range(max_d):
        for b in data_blocks:
            if i < len(b):
                out.append(b[i])
    for i in range(ec_per_blk):
        for b in ec_blocks:
            out.append(b[i])
    return out


def _format_bits(mask_id):
    # ECC Level L = 01
    data = (0b01 << 3) | mask_id
    rem = data
    for _ in range(10):
        rem = (rem << 1) ^ (0x537 if (rem >> 9) & 1 else 0)
    return ((data << 10) | rem) ^ 0x5412


def _make_matrix(payload_bytes):
    ver = _choose_version(len(payload_bytes))
    size = ver * 4 + 17
    mat = [[False] * size for _ in range(size)]
    func = [[False] * size for _ in range(size)]

    def set_func(r, c, val):
        if 0 <= r < size and 0 <= c < size:
            mat[r][c] = bool(val)
            func[r][c] = True

    # 1. 定位图形（3 个角）
    def finder(tr, tc):
        for dr in range(-1, 8):
            for dc in range(-1, 8):
                r, c = tr + dr, tc + dc
                if 0 <= r < size and 0 <= c < size:
                    inside = 0 <= dr <= 6 and 0 <= dc <= 6
                    on_border = dr in (0, 6) or dc in (0, 6)
                    in_center = 2 <= dr <= 4 and 2 <= dc <= 4
                    set_func(r, c, inside and (on_border or in_center))

    finder(0, 0)
    finder(0, size - 7)
    finder(size - 7, 0)

    # 2. 对齐图形
    align = _VER_SPEC[ver][6]
    for r in align:
        for c in align:
            if (r == 6 and c == 6) or (r == 6 and c == size - 7) or (r == size - 7 and c == 6):
                continue
            for dr in range(-2, 3):
                for dc in range(-2, 3):
                    d = max(abs(dr), abs(dc))
                    set_func(r + dr, c + dc, d != 1)

    # 3. 定时图形
    for i in range(8, size - 8):
        set_func(6, i, i % 2 == 0)
        set_func(i, 6, i % 2 == 0)

    # 4. 暗模块与格式保留位
    set_func(size - 8, 8, True)
    for i in range(9):
        if i != 6:
            set_func(8, i, False)
            set_func(i, 8, False)
    for i in range(8):
        set_func(8, size - 1 - i, False)
        set_func(size - 1 - i, 8, False)

    # 5. Version 7..10 版本信息区
    if ver in _VER_BITS:
        vb = _VER_BITS[ver]
        for i in range(18):
            bit = (vb >> i) & 1
            a = size - 11 + (i % 3)
            b = i // 3
            set_func(a, b, bit)
            set_func(b, a, bit)

    # 6. 放置数据位（蛇形自右下向上）
    cws = _encode_codewords(payload_bytes, ver)
    bits = [(b >> i) & 1 for b in cws for i in range(7, -1, -1)]
    bi = 0
    up = True
    col = size - 1
    while col > 0:
        if col == 6:
            col -= 1
        rows = range(size - 1, -1, -1) if up else range(size)
        for r in rows:
            for dc in (0, -1):
                c = col + dc
                if not func[r][c]:
                    mat[r][c] = bool(bits[bi]) if bi < len(bits) else False
                    bi += 1
        col -= 2
        up = not up

    # 7. 选用均衡掩码（mask 0: (r + c) % 2 == 0 评估最优掩码 0..7）
    mask_fns = (
        lambda r, c: (r + c) % 2 == 0,
        lambda r, c: r % 2 == 0,
        lambda r, c: c % 3 == 0,
        lambda r, c: (r + c) % 3 == 0,
        lambda r, c: ((r // 2) + (c // 3)) % 2 == 0,
        lambda r, c: ((r * c) % 2) + ((r * c) % 3) == 0,
        lambda r, c: (((r * c) % 2) + ((r * c) % 3)) % 2 == 0,
        lambda r, c: (((r + c) % 2) + ((r * c) % 3)) % 2 == 0,
    )

    def apply_mask(m_id):
        fn = mask_fns[m_id]
        grid = [row[:] for row in mat]
        for r in range(size):
            for c in range(size):
                if not func[r][c] and fn(r, c):
                    grid[r][c] = not grid[r][c]
        fb = _format_bits(m_id)
        for i in range(6):
            grid[8][i] = bool((fb >> (14 - i)) & 1)
        grid[8][7] = bool((fb >> 8) & 1)
        grid[8][8] = bool((fb >> 7) & 1)
        grid[7][8] = bool((fb >> 6) & 1)
        for i in range(6):
            grid[5 - i][8] = bool((fb >> (5 - i)) & 1)
        for i in range(8):
            grid[8][size - 1 - i] = bool((fb >> i) & 1)
        for i in range(7):
            grid[size - 7 + i][8] = bool((fb >> (14 - i)) & 1)
        return grid

    def penalty(grid):
        score = 0
        for r in range(size):
            run = 1
            for c in range(1, size):
                if grid[r][c] == grid[r][c - 1]:
                    run += 1
                    if run == 5:
                        score += 3
                    elif run > 5:
                        score += 1
                else:
                    run = 1
        for c in range(size):
            run = 1
            for r in range(1, size):
                if grid[r][c] == grid[r - 1][c]:
                    run += 1
                    if run == 5:
                        score += 3
                    elif run > 5:
                        score += 1
                else:
                    run = 1
        for r in range(size - 1):
            for c in range(size - 1):
                v = grid[r][c]
                if v == grid[r][c + 1] == grid[r + 1][c] == grid[r + 1][c + 1]:
                    score += 3
        dark = sum(1 for r in range(size) for c in range(size) if grid[r][c])
        score += abs(dark * 20 - size * size * 10) // (size * size) * 10
        return score

    best_grid = None
    best_pen = 1 << 30
    for mid in range(8):
        g = apply_mask(mid)
        p = penalty(g)
        if p < best_pen:
            best_pen = p
            best_grid = g
    return best_grid


def render_svg(text, border=4, size_px=220):
    """把文本渲染为内联 SVG 字符串（白底黑块，适合直接嵌入 HTML）"""
    grid = _make_matrix(str(text).encode("utf-8"))
    n = len(grid)
    vb = n + border * 2
    rects = []
    for r, row in enumerate(grid):
        c = 0
        while c < n:
            if row[c]:
                start = c
                while c < n and row[c]:
                    c += 1
                rects.append("M%d,%dh%dv1h-%dz" % (start + border, r + border, c - start, c - start))
            else:
                c += 1
    d = "".join(rects)
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" '
        'viewBox="0 0 %d %d" shape-rendering="crispEdges">'
        '<rect width="100%%" height="100%%" fill="#ffffff" rx="2"/>'
        '<path d="%s" fill="#191724"/></svg>'
    ) % (size_px, size_px, vb, vb, d)
