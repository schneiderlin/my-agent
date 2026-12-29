$ErrorActionPreference = 'Stop'
$rsa=[Security.Cryptography.RSACryptoServiceProvider]::new(3072)
$rsa.PersistKeyInCsp=$false
Set-Content public.xml $rsa.ToXmlString($false)
Set-Content private.xml $rsa.ToXmlString($true)
Add-Type -OutputAssembly 'dist/My Agent Runner/my-agent-runner.exe' -OutputType WindowsApplication -TypeDefinition @'
using System.IO;
using System.Threading;
class Fake {
  static int Main(string[] args) {
    if (args[0] == "--handoff") {
      string name = @"Local\MyAgent-" + args[1];
      using (var ready = new EventWaitHandle(false, EventResetMode.ManualReset, name + "-ready")) {
        System.Console.WriteLine("waiting");
        if (!ready.WaitOne(30000)) return 10;
        if (args[2] == "cancel") return 0;
        using (var commit = EventWaitHandle.OpenExisting(name + "-commit")) commit.Set();
        return 0;
      }
    }
    if (args.Length == 2) {
      string id = System.Environment.GetEnvironmentVariable("MY_AGENT_UPDATE_START");
      if (id == null) return 11;
      File.AppendAllText(args[1]+"/starts", "started\n");
      if (File.Exists(args[1]+"/fail-start")) return 12;
      using (var started = EventWaitHandle.OpenExisting(@"Local\MyAgent-"+id+"-started")) started.Set();
      return 0;
    }
    if (args[2] != "--desktop-update-probe" || !File.Exists(args[1]+"/desktop-update-probe.marker")) return 8;
    string path = args[1]+"/local/server/data";
    string value = File.ReadAllText(path);
    File.WriteAllText(path,"migrated");
    return value == "good" ? 0 : 9;
  }
}
'@
