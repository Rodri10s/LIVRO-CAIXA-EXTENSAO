package br.com.livrocaixa.view;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.COM.Unknown;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.KnownFolders;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.platform.win32.Shell32Util;
import com.sun.jna.platform.win32.WTypes;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.File;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Janela "Salvar como" de PDF. No Windows usa a caixa de diálogo do próprio sistema (IFileSaveDialog, a mesma
 * do Word e do navegador); fora do Windows, ou se algo falhar, usa o seletor do Swing.
 */
final class SalvarComo {
    private static final Logger LOG = Logger.getLogger(SalvarComo.class.getName());

    private SalvarComo() {}

    /**
     * Pergunta onde salvar o PDF.
     *
     * @param dono          janela que fica bloqueada enquanto a caixa está aberta
     * @param titulo        título da caixa
     * @param nomeSugerido  nome de arquivo sugerido (ex.: relatorio-saidas.pdf)
     * @return o arquivo escolhido (sempre terminando em .pdf), ou vazio se o usuário cancelar
     */
    static Optional<Path> pdf(Component dono, String titulo, String nomeSugerido) {
        return pdf(dono, titulo, nomeSugerido, null);
    }

    /** Igual a {@link #pdf(Component, String, String)}, abrindo direto em {@code pasta} (usado em testes). */
    static Optional<Path> pdf(Component dono, String titulo, String nomeSugerido, Path pasta) {
        Window janela = dono == null ? null : dono instanceof Window w ? w : SwingUtilities.getWindowAncestor(dono);
        if (Platform.isWindows()) {
            try {
                return comPdf(DialogoWindows.mostrar(janela, titulo, nomeSugerido, pasta));
            } catch (Throwable falha) { // inclui UnsatisfiedLinkError da JNA
                LOG.log(Level.WARNING, "Caixa de diálogo do Windows indisponível; usando a do Java", falha);
            }
        }
        return comPdf(seletorSwing(janela, titulo, nomeSugerido, pasta));
    }

    private static Optional<Path> comPdf(Optional<Path> escolhido) {
        return escolhido.map(p -> p.getFileName().toString().toLowerCase().endsWith(".pdf") ? p
                : p.resolveSibling(p.getFileName() + ".pdf"));
    }

    private static Optional<Path> seletorSwing(Window dono, String titulo, String nomeSugerido, Path pasta) {
        JFileChooser chooser = new JFileChooser(pasta == null ? null : pasta.toFile());
        chooser.setDialogTitle(titulo);
        chooser.setFileFilter(new FileNameExtensionFilter("Documento PDF (*.pdf)", "pdf"));
        chooser.setSelectedFile(new File(nomeSugerido));
        if (chooser.showSaveDialog(dono) != JFileChooser.APPROVE_OPTION) return Optional.empty();
        File f = chooser.getSelectedFile();
        if (f.exists() && !TelaLivroCaixa.confirm(dono, "O arquivo \"" + f.getName() + "\" já existe. Substituir?")) {
            return Optional.empty();
        }
        return Optional.of(f.toPath());
    }

    /** IFileSaveDialog via COM. Índices da vtable conforme ShObjIdl_core.h (IUnknown 0-2, IModalWindow 3). */
    private static final class DialogoWindows {
        private static final Guid.GUID CLSID_FILE_SAVE_DIALOG = new Guid.GUID("{C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}");
        private static final Guid.GUID IID_IFILE_SAVE_DIALOG = new Guid.GUID("{84BCCD23-5FDE-4CDB-AEA4-AF64B83D78AB}");
        private static final Guid.GUID IID_ISHELL_ITEM = new Guid.GUID("{43826D1E-E718-42EE-BC55-A1E261C37BFE}");

        private static final int SHOW = 3, SET_FILE_TYPES = 4, SET_FILE_TYPE_INDEX = 5, SET_OPTIONS = 9, GET_OPTIONS = 10,
                SET_DEFAULT_FOLDER = 11, SET_FOLDER = 12, SET_FILE_NAME = 15, SET_TITLE = 17, GET_RESULT = 20,
                SET_DEFAULT_EXTENSION = 22;
        private static final int ITEM_GET_DISPLAY_NAME = 5;
        private static final int SIGDN_FILESYSPATH = 0x80058000;
        private static final int FOS_OVERWRITEPROMPT = 0x2, FOS_STRICTFILETYPES = 0x4, FOS_FORCEFILESYSTEM = 0x40,
                FOS_PATHMUSTEXIST = 0x800;
        private static final int CANCELADO = 0x800704C7; // HRESULT_FROM_WIN32(ERROR_CANCELLED)

        interface Shell32Extra extends StdCallLibrary {
            Shell32Extra INSTANCE = Native.load("shell32", Shell32Extra.class, W32APIOptions.DEFAULT_OPTIONS);

            WinNT.HRESULT SHCreateItemFromParsingName(WString caminho, Pointer contexto, Guid.GUID riid, PointerByReference item);
        }

        @Structure.FieldOrder({"pszName", "pszSpec"})
        public static final class FiltroTipo extends Structure {
            public WString pszName;
            public WString pszSpec;
        }

        /** Objeto COM com chamada direta à vtable. */
        private static final class Com extends Unknown {
            Com(Pointer p) { super(p); }

            int chamar(int indice, Object... args) {
                Object[] comThis = new Object[args.length + 1];
                comThis[0] = getPointer();
                System.arraycopy(args, 0, comThis, 1, args.length);
                return _invokeNativeInt(indice, comThis);
            }
        }

        /**
         * Mostra a caixa numa thread COM própria (STA) e mantém a fila de eventos do Swing andando enquanto isso,
         * para a janela do sistema continuar se redesenhando.
         */
        static Optional<Path> mostrar(Window dono, String titulo, String nomeSugerido, Path pasta) throws Exception {
            Pointer hwnd = dono != null && dono.isDisplayable() ? Native.getWindowPointer(dono) : null;
            AtomicReference<Optional<Path>> resultado = new AtomicReference<>(Optional.empty());
            AtomicReference<Throwable> erro = new AtomicReference<>();
            SecondaryLoop laco = EventQueue.isDispatchThread()
                    ? Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop() : null;
            Thread t = new Thread(() -> {
                try {
                    resultado.set(executar(hwnd, titulo, nomeSugerido, pasta));
                } catch (Throwable e) {
                    erro.set(e);
                } finally {
                    if (laco != null) laco.exit();
                }
            }, "salvar-como");
            t.setDaemon(true);
            t.start();
            if (laco != null) laco.enter();
            t.join();
            if (erro.get() instanceof Exception e) throw e;
            if (erro.get() instanceof Error e) throw e;
            return resultado.get();
        }

        private static Optional<Path> executar(Pointer hwnd, String titulo, String nomeSugerido, Path pasta) {
            WinNT.HRESULT init = Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED);
            boolean desinicializar = init.intValue() >= 0; // S_OK ou S_FALSE
            Com dialogo = null;
            try {
                PointerByReference ref = new PointerByReference();
                verificar(Ole32.INSTANCE.CoCreateInstance(CLSID_FILE_SAVE_DIALOG, null, WTypes.CLSCTX_INPROC_SERVER,
                        IID_IFILE_SAVE_DIALOG, ref).intValue(), "CoCreateInstance");
                dialogo = new Com(ref.getValue());

                FiltroTipo[] filtros = (FiltroTipo[]) new FiltroTipo().toArray(1);
                filtros[0].pszName = new WString("Documento PDF (*.pdf)");
                filtros[0].pszSpec = new WString("*.pdf");
                filtros[0].write();
                verificar(dialogo.chamar(SET_FILE_TYPES, 1, filtros[0].getPointer()), "SetFileTypes");
                dialogo.chamar(SET_FILE_TYPE_INDEX, 1);
                IntByReference opcoes = new IntByReference();
                verificar(dialogo.chamar(GET_OPTIONS, opcoes), "GetOptions");
                verificar(dialogo.chamar(SET_OPTIONS, opcoes.getValue() | FOS_OVERWRITEPROMPT | FOS_STRICTFILETYPES
                        | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST), "SetOptions");
                dialogo.chamar(SET_TITLE, new WString(titulo));
                dialogo.chamar(SET_FILE_NAME, new WString(nomeSugerido));
                dialogo.chamar(SET_DEFAULT_EXTENSION, new WString("pdf"));
                if (pasta != null) {
                    definirPasta(dialogo, SET_FOLDER, pasta.toAbsolutePath().toString());
                } else {
                    try { // primeira vez: Documentos; depois o Windows lembra a última pasta usada
                        definirPasta(dialogo, SET_DEFAULT_FOLDER, Shell32Util.getKnownFolderPath(KnownFolders.FOLDERID_Documents));
                    } catch (RuntimeException semDocumentos) {
                        LOG.log(Level.FINE, "Pasta Documentos indisponível", semDocumentos);
                    }
                }

                int mostrou = dialogo.chamar(SHOW, hwnd);
                if (mostrou == CANCELADO) return Optional.empty();
                verificar(mostrou, "Show");

                PointerByReference itemRef = new PointerByReference();
                verificar(dialogo.chamar(GET_RESULT, itemRef), "GetResult");
                Com item = new Com(itemRef.getValue());
                try {
                    PointerByReference caminho = new PointerByReference();
                    verificar(item.chamar(ITEM_GET_DISPLAY_NAME, SIGDN_FILESYSPATH, caminho), "GetDisplayName");
                    try {
                        return Optional.of(Path.of(caminho.getValue().getWideString(0)));
                    } finally {
                        Ole32.INSTANCE.CoTaskMemFree(caminho.getValue());
                    }
                } finally {
                    item.Release();
                }
            } finally {
                if (dialogo != null) dialogo.Release();
                if (desinicializar) Ole32.INSTANCE.CoUninitialize();
            }
        }

        private static void definirPasta(Com dialogo, int metodo, String pasta) {
            PointerByReference item = new PointerByReference();
            WinNT.HRESULT hr = Shell32Extra.INSTANCE.SHCreateItemFromParsingName(new WString(pasta), null, IID_ISHELL_ITEM, item);
            if (hr.intValue() < 0) return; // pasta inexistente: deixa o Windows escolher
            Com shellItem = new Com(item.getValue());
            try {
                dialogo.chamar(metodo, shellItem.getPointer());
            } finally {
                shellItem.Release();
            }
        }

        private static void verificar(int hresult, String etapa) {
            if (hresult < 0) throw new IllegalStateException(etapa + " falhou: 0x" + Integer.toHexString(hresult));
        }
    }
}
