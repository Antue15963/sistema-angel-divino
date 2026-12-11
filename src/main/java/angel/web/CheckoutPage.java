package angel.web;

import java.util.Objects;

import static angel.data.Database.Row;

final class CheckoutPage extends ViewSupport {
    CheckoutPage(Http.Request request) {
        super(request, false);
    }

    String render(Row record, String back, String error) {
        StringBuilder html = new StringBuilder();
        html.append("""
            <!doctype html>
            <html lang="es-PE">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Pasarela de demostración | Ángel Divino Bus</title>
              <link rel="icon" type="image/png" href="\
            """);
        html.append(escape(url("static", "filename", "img/brand.png")));
        html.append("""
            ">
              <link rel="stylesheet" href="\
            """);
        html.append(escape(url("static", "filename", "styles.css")));
        html.append("""
            ">
            </head>
            <body>
            <main class="shell page centered">
              <div class="page-head"><div><h1>Pasarela de demostración</h1><p>Los resultados de esta pasarela no generan cargos reales.</p></div></div>
            \s\s\
            """);
        if (truth(error)) {
            html.append("""
                
                    <p class="notice error" role="alert">\
                """);
            html.append(escape(error));
            html.append("""
                </p>
                \s\s\
                """);
        } else {
            html.append("""
                
                  <section class="card pad stack-form">
                    <p class="code">\
                """);
            html.append(escape(record.get("reserva")));
            html.append("""
                </p>
                    <strong class="total">S/\s\
                """);
            html.append(escape(format("%.2f", record.get("monto"))));
            html.append("""
                </strong>
                \s\s\s\s\
                """);
            if (Objects.equals(record.get("estado"), "PENDIENTE") && !truth(record.get("notificar_desde"))) {
                html.append("""
                    
                          <form class="stack-form" method="post">
                            <button class="btn primary" type="submit" name="resultado" value="APROBADO">Aprobar pago de prueba</button>
                            <button class="btn danger" type="submit" name="resultado" value="RECHAZADO">Rechazar pago de prueba</button>
                            <button class="btn ghost" type="submit" name="resultado" value="TARDIO">Aprobar después del vencimiento</button>
                          </form>
                    \s\s\s\s\
                    """);
            } else if (Objects.equals(record.get("estado"), "PENDIENTE")) {
                html.append("""
                    
                          <p class="notice warning">La aprobación se enviará después de vencer la reserva.</p>
                    \s\s\s\s\
                    """);
            } else {
                html.append("""
                    
                          <p class="notice\s\
                    """);
                html.append(escape((Objects.equals(record.get("estado"), "APROBADO") ? "success" : "error")));
                html.append("\" role=\"status\">Resultado del proveedor: ");
                html.append(escape(lower(record.get("estado"))));
                html.append("""
                    .</p>
                    \s\s\s\s\
                    """);
            }
            html.append("""
                
                    <a class="btn ghost" href="\
                """);
            html.append(escape(back));
            html.append("""
                ">Volver a mi reserva</a>
                  </section>
                \s\s\
                """);
        }
        html.append("""
            
            </main>
            </body>
            </html>\
            """);
        return html.toString();
    }
}
