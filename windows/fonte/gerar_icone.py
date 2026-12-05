# Gera o icone do Xerife Desk (o mesmo desenho do icone do APK): XerifeDesk.ico e docs/imagens/logo.png
import os, sys
from PIL import Image, ImageDraw
aqui = os.path.dirname(os.path.abspath(__file__))
E = 4  # desenha em 4x e reduz (bordas lisas)
def icone(t=192):
    im = Image.new("RGBA", (192 * E, 192 * E), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    def caixa(x, y, w, h, r, cor): d.rounded_rectangle([x * E, y * E, (x + w) * E, (y + h) * E], r * E / 2, fill=cor)
    caixa(8, 8, 176, 176, 56, (16, 14, 30, 255))
    # degrade violeta -> azul na tela do monitor
    g = Image.new("RGBA", (132 * E, 92 * E))
    gd = ImageDraw.Draw(g)
    for i in range(132 * E + 92 * E):
        f = i / (132 * E + 92 * E)
        c = tuple(int(a + (b - a) * f) for a, b in zip((139, 108, 255), (63, 169, 245))) + (255,)
        gd.line([(i, 0), (0, i)], fill=c)
    m = Image.new("L", g.size, 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, g.size[0] - 1, g.size[1] - 1], 18 * E / 2, fill=255)
    im.paste(g, (30 * E, 40 * E), m)
    caixa(30, 114, 132, 18, 8, (10, 10, 20, 150))
    caixa(38, 118, 10, 10, 4, (255, 255, 255, 255))
    caixa(56, 120, 8, 6, 3, (255, 255, 255, 200))
    caixa(70, 120, 8, 6, 3, (255, 255, 255, 200))
    caixa(82, 132, 28, 16, 2, (255, 255, 255, 255))
    caixa(58, 146, 76, 10, 5, (255, 255, 255, 230))
    return im.resize((t, t), Image.LANCZOS)
icone(256).save(os.path.join(aqui, "XerifeDesk.ico"), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
icone(256).save(os.path.join(aqui, "..", "..", "docs", "imagens", "logo.png"))
print("ok")
