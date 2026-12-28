package code_intelligence;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import javax.tools.*;
import javax.lang.model.element.Element;
import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;

/** No disk-backed compilation units, annotation processors, or application classpath. */
public final class JavaFacts {
    private static final class Source extends SimpleJavaFileObject {
        final String text, path;
        Source(String path, String text, int id) {
            super(URI.create("mem:///u" + id + "/" + path.substring(path.lastIndexOf('/')+1)), Kind.SOURCE);
            this.path = path;
            this.text = text;
        }
        public CharSequence getCharContent(boolean ignore) { return text; }
    }

    public static List<List<Object>> extract(Map<String,String> inputs, String caller) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var files = new LinkedHashMap<URI,Source>();
        inputs.forEach((path,text) -> {
            var source = new Source(path, text, files.size());
            files.put(source.toUri(), source);
        });
        var facts = new ArrayList<List<Object>>();
        try (var fm = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            fm.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of());
            fm.setLocationFromPaths(StandardLocation.SOURCE_PATH, List.of());
            var task = (JavacTask) compiler.getTask(null, fm, diagnostics,
                    List.of("-proc:none", "-implicit:none", "-Xmaxerrs", "10000"), null, files.values());
            var units = task.parse();
            task.analyze();
            var trees = Trees.instance(task);
            var pos = trees.getSourcePositions();
            for (var unit : units) {
                var source = files.get(unit.getSourceFile().toUri());
                if (!caller.equals(source.path)) continue;
                var errors = diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR
                        && d.getSource() != null && d.getSource().toUri().equals(source.toUri())).toList();
                new TreePathScanner<Void,Void>() {
                    void record(Tree node, String name) {
                        long end = pos.getEndPosition(unit, node), start = end - name.length();
                        if (start < 0 || !source.text.startsWith(name, (int)start)) return;
                        Element element = trees.getElement(getCurrentPath());
                        var target = element == null ? null : trees.getPath(element);
                        if (target == null) return;
                        var parent = getCurrentPath().getParentPath().getLeaf();
                        long stop = parent instanceof MethodInvocationTree call && call.getMethodSelect() == node
                                ? pos.getEndPosition(unit, parent) : end;
                        if (errors.stream().anyMatch(d -> d.getPosition() >= pos.getStartPosition(unit,node)
                                && d.getPosition() < stop)) return;
                        var dest = target.getCompilationUnit();
                        var file = files.get(dest.getSourceFile().toUri());
                        var leaf = target.getLeaf();
                        int a = (int)pos.getStartPosition(dest, leaf), b = (int)pos.getEndPosition(dest, leaf);
                        if (a < 0 || b <= a || !element.getSimpleName().contentEquals(name)) return;
                        // Declaration starts can point at an annotation, not the identifier.
                        String suffix = leaf instanceof MethodTree ? "\\s*\\(" : "(?![\\p{javaJavaIdentifierPart}])";
                        var match = Pattern.compile("(?<![\\p{javaJavaIdentifierPart}])" + Pattern.quote(name) + suffix)
                                .matcher(file.text).region(a,b);
                        if (!match.find()) return;
                        int at = match.start();
                        // javac's LineMap expands tabs. Browser positions count UTF-16 code units.
                        facts.add(List.of(unit.getLineMap().getLineNumber(start), start-source.text.lastIndexOf('\n',(int)start-1),
                                name.length(), file.path, dest.getLineMap().getLineNumber(at), at-file.text.lastIndexOf('\n',at-1),
                                element.toString(), element.getKind().name()));
                    }
                    public Void visitIdentifier(IdentifierTree n, Void v) {
                        record(n,n.getName().toString()); return super.visitIdentifier(n,v);
                    }
                    public Void visitMemberSelect(MemberSelectTree n, Void v) {
                        record(n,n.getIdentifier().toString()); return super.visitMemberSelect(n,v);
                    }
                }.scan(unit,null);
            }
        }
        return facts;
    }
}
