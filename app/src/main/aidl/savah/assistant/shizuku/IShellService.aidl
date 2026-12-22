package savah.assistant.shizuku;

interface IShellService {
    // Shizuku calls this number to stop the service.
    void destroy() = 16777114;
    String run(in String[] argv) = 1;
}
