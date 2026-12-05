// Chamadas do Windows (user32) usadas para prender o mouse, o hook de teclado e o cursor.
using System;
using System.Runtime.InteropServices;
using System.Text;

namespace XerifeDesk
{
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }
    [StructLayout(LayoutKind.Sequential)] public struct PT { public int X, Y; }
    [StructLayout(LayoutKind.Sequential)]
    public struct KBD { public uint vk, scan, flags, time; public IntPtr extra; }
    [StructLayout(LayoutKind.Sequential)]
    public struct ICONINFO { public bool fIcon; public int xHot, yHot; public IntPtr hbmMask, hbmColor; }

    public delegate IntPtr HookProc(int code, IntPtr wParam, IntPtr lParam);
    public delegate bool EnumProc(IntPtr h, IntPtr lp);

    public static class Nativo
    {
        [DllImport("user32.dll", SetLastError = true)] public static extern IntPtr SetWindowsHookEx(int id, HookProc p, IntPtr mod, uint thread);
        [DllImport("user32.dll")] public static extern bool UnhookWindowsHookEx(IntPtr h);
        [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
        [DllImport("user32.dll")] public static extern IntPtr CallNextHookEx(IntPtr h, int code, IntPtr w, IntPtr l);
        [DllImport("kernel32.dll", CharSet = CharSet.Auto)] public static extern IntPtr GetModuleHandle(string n);
        [DllImport("user32.dll")] public static extern bool ClipCursor(ref RECT r);
        [DllImport("user32.dll")] public static extern bool ClipCursor(IntPtr r);
        [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc p, IntPtr lp);
        [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
        [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
        [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);
        [DllImport("user32.dll", CharSet = CharSet.Auto)] public static extern int GetWindowText(IntPtr h, StringBuilder sb, int max);
        [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr h, out RECT r);
        [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr h, ref PT p);
        [DllImport("user32.dll")] public static extern bool GetCursorPos(out PT p);
        [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
        [DllImport("user32.dll")] public static extern bool BringWindowToTop(IntPtr h);
        [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
        [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
        [DllImport("user32.dll")] public static extern IntPtr WindowFromPoint(PT p);
        [DllImport("user32.dll")] public static extern IntPtr GetAncestor(IntPtr h, uint f);
        [DllImport("user32.dll")] public static extern bool SetSystemCursor(IntPtr hcur, uint id);
        [DllImport("user32.dll")] public static extern bool SystemParametersInfo(uint a, uint b, IntPtr c, uint d);
        [DllImport("user32.dll")] public static extern IntPtr CreateIconIndirect(ref ICONINFO i);
        [DllImport("user32.dll")] public static extern bool GetIconInfo(IntPtr h, out ICONINFO i);
        [DllImport("user32.dll")] public static extern bool DestroyIcon(IntPtr h);
        [DllImport("kernel32.dll")] public static extern bool AttachConsole(uint pid);
        [DllImport("kernel32.dll")] public static extern bool FreeConsole();
        [DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr h, bool add);
        [DllImport("kernel32.dll")] public static extern bool GenerateConsoleCtrlEvent(uint ev, uint grupo);
        [DllImport("user32.dll")] public static extern IntPtr SetThreadDpiAwarenessContext(IntPtr c);
        [DllImport("gdi32.dll")] public static extern bool DeleteObject(IntPtr h);

        // procura a janela visivel do processo (pid) cujo titulo contem o texto
        public static IntPtr AcharJanela(int pid, string titulo)
        {
            IntPtr achada = IntPtr.Zero;
            EnumWindows(delegate(IntPtr h, IntPtr lp)
            {
                uint p; GetWindowThreadProcessId(h, out p);
                if (p == (uint)pid && IsWindowVisible(h))
                {
                    StringBuilder sb = new StringBuilder(256); GetWindowText(h, sb, 256);
                    if (sb.ToString().IndexOf(titulo, StringComparison.OrdinalIgnoreCase) >= 0) { achada = h; return false; }
                }
                return true;
            }, IntPtr.Zero);
            return achada;
        }

        // area interna da janela em coordenadas da tela
        public static bool AreaCliente(IntPtr h, out RECT r)
        {
            r = new RECT();
            RECT c; if (!GetClientRect(h, out c)) return false;
            PT a = new PT(); a.X = 0; a.Y = 0; ClientToScreen(h, ref a);
            r.L = a.X; r.T = a.Y; r.R = a.X + c.R; r.B = a.Y + c.B;
            return c.R > 0 && c.B > 0;
        }
    }
}
