package com.bcsystems.bonds.service.impl;

import com.bcsystems.bonds.domain.*;
import com.bcsystems.bonds.repository.*;
import com.bcsystems.bonds.service.WhatsAppService;
import com.bcsystems.bonds.event.CreditoAsignadoEvent;
import com.bcsystems.bonds.event.SolicitudCreditoCreadaEvent;
import com.bcsystems.bonds.event.SolicitudCreditoResueltaEvent;
import com.bcsystems.bonds.event.VentaCreditoCreadaEvent;
import com.bcsystems.bonds.event.AbonoRegistradoEvent;
import com.bcsystems.bonds.event.VentaCanceladaEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.text.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WhatsAppServiceImpl implements WhatsAppService {
    private static final Logger log = LoggerFactory.getLogger(WhatsAppServiceImpl.class);
    private final MensajeWhatsAppRepository mensajeRepository;
    private final CreditoRepository creditoRepository;
    private final PersonaRepository personaRepository;
    private final ParcialidadCreditoRepository parcialidadRepository;
    private final VentaDetalleRepository detalleRepository;
    private final VentaPagoRepository pagoRepository;
    private final SolicitudCreditoRepository solicitudRepository;
    private final VentaRepository ventaRepository;
    private final AbonoRepository abonoRepository;

    @Value("${wasender.enabled:true}") private boolean enabled;
    @Value("${wasender.api-url:https://wasenderapi.com/api}") private String apiUrl;
    @Value("${wasender.api-token:}") private String apiToken;
    @Value("${wasender.country-code:52}") private String countryCode;
    @Value("${wasender.time-zone:America/Mexico_City}") private String timeZone;

    private RestClient restClient = RestClient.builder().build();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarCreditoAsignado(CreditoAsignadoEvent event) {
        Integer idCredito = event.idCredito();
        Integer idCobradorAnterior = event.idCobradorAnterior();
        Integer idCobradorNuevo = event.idCobradorNuevo();
        Credito credito = creditoRepository.findById(idCredito).orElse(null);
        if (credito == null) return;
        if (idCobradorAnterior != null && !idCobradorAnterior.equals(idCobradorNuevo)) {
            Persona anterior = personaRepository.findById(idCobradorAnterior).orElse(null);
            if (anterior != null) enviarUnaVez(anterior.getTelefono(), "REASIGNACION_RETIRO",
                    "credito:" + idCredito + ":cobrador:" + anterior.getIdPersona(),
                    "⚠️ COBRANZA REASIGNADA\n\nHola, " + nombre(anterior) + ".\n\nEl crédito " +
                            valor(credito.getFolio(), "#" + idCredito) + " del cliente " + nombre(credito.getCliente()) +
                            " ya no se encuentra asignado a tu cartera.");
        }
        Persona nuevo = credito.getCobrador();
        if (nuevo != null && (idCobradorAnterior == null || !nuevo.getIdPersona().equals(idCobradorAnterior))) {
            log.info("WhatsApp de crédito asignado: credito={}, cobrador={}, telefonoConfigurado={}", idCredito,
                    nuevo.getIdPersona(), nuevo.getTelefono() != null && !nuevo.getTelefono().isBlank());
            enviarUnaVez(nuevo.getTelefono(), "CREDITO_ASIGNADO",
                    "credito:" + idCredito + ":cobrador:" + nuevo.getIdPersona(), mensajeCredito(credito, nuevo));
        }
    }

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarSolicitudCreditoResuelta(SolicitudCreditoResueltaEvent event) {
        SolicitudCredito solicitud = solicitudRepository.findById(event.idSolicitud()).orElse(null);
        if (solicitud == null || solicitud.getCliente() == null) return;
        String referencia = "solicitud:" + event.idSolicitud() + ":cliente:" + solicitud.getCliente().getIdCliente();
        String mensaje;
        if ("APROBADA".equalsIgnoreCase(solicitud.getEstado())) {
            mensaje = "🎉 ¡FELICIDADES, " + nombre(solicitud.getCliente()) + "!\n\n" +
                    "Tu solicitud de crédito fue APROBADA.\n\n" +
                    "📋 Solicitud: #" + solicitud.getIdSolicitud() + "\n" +
                    "💰 Monto aprobado: $" + dinero(solicitud.getMontoAprobado()) + "\n" +
                    ("AUMENTO_LINEA".equals(solicitud.getTipoSolicitud())
                            ? "🏦 Tu nueva línea de crédito ha sido actualizada.\n"
                            : "✅ Ya puedes utilizar tu línea de crédito.\n") +
                    "\nGracias por confiar en nosotros.";
        } else if ("RECHAZADA".equalsIgnoreCase(solicitud.getEstado())) {
            mensaje = "📋 ACTUALIZACIÓN DE SOLICITUD\n\nHola, " + nombre(solicitud.getCliente()) + ".\n\n" +
                    "Tu solicitud de crédito #" + solicitud.getIdSolicitud() + " no fue aprobada en esta ocasión." +
                    "\n\nMotivo: " + valor(solicitud.getObservaciones(), "Sin observaciones") +
                    "\n\nSi deseas más información, comunícate con nosotros.";
        } else return;
        enviarUnaVez(telefonoCliente(solicitud.getCliente()), "SOLICITUD_RESUELTA", referencia, mensaje);
    }

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarVentaCreditoCreada(VentaCreditoCreadaEvent event) {
        Venta venta = ventaRepository.findById(event.idVenta()).orElse(null);
        if (venta == null || venta.getCliente() == null) return;
        Credito credito = creditoRepository.findByVentaIdVenta(event.idVenta()).orElse(null);
        if (credito == null) return;
        List<VentaDetalle> detalles = detalleRepository.findByVentaIdVenta(event.idVenta());
        String productos = detalles.stream()
                .map(d -> "- " + d.getCantidad() + " x " + valor(d.getProducto() == null ? d.getDescripcion() : d.getProducto().getNombre(), "Producto") +
                        " ($" + dinero(d.getSubtotal()) + ")")
                .collect(Collectors.joining("\n"));
        double anticipo = pagoRepository.findByVentaIdVenta(event.idVenta()).stream()
                .filter(p -> p.getTipoPago() != null && !"credito".equalsIgnoreCase(p.getTipoPago().getNombre())
                        && !"crédito".equalsIgnoreCase(p.getTipoPago().getNombre()))
                .mapToDouble(p -> p.getMonto() == null ? 0 : p.getMonto()).sum();
        String mensaje = "🎉 ¡GRACIAS POR TU COMPRA, " + nombre(venta.getCliente()) + "!\n\n" +
                "🧾 VENTA A CRÉDITO: #" + venta.getIdVenta() + "\n\n" +
                "🛒 PRODUCTOS\n" + valor(productos, "Sin productos") + "\n\n" +
                "💰 Total de la venta: $" + dinero(venta.getTotal()) + "\n" +
                "💵 Anticipo registrado: $" + dinero(anticipo) + "\n" +
                "🏦 Saldo financiado: $" + dinero(credito.getCapitalFinanciado()) + "\n" +
                "📅 Plazo: " + credito.getPlazoMeses() + " meses\n" +
                "💳 Parcialidades: " + credito.getNumeroParcialidades() + "\n" +
                "📆 Primer pago: " + (credito.getFechaPrimerPago() == null ? "Por confirmar" : credito.getFechaPrimerPago().format(DATE)) +
                "\n\nConserva este mensaje como comprobante de tu crédito.";
        enviarUnaVez(telefonoCliente(venta.getCliente()), "VENTA_CREDITO", "venta:" + event.idVenta(), mensaje);
    }

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarAbonoRegistrado(AbonoRegistradoEvent event) {
        Abono abono = abonoRepository.findById(event.idAbono()).orElse(null);
        if (abono == null || abono.getCredito() == null || abono.getCredito().getCliente() == null) return;
        Credito credito = abono.getCredito();
        double saldoNuevo = credito.getSaldoPendiente() == null ? 0 : credito.getSaldoPendiente();
        double saldoAnterior = saldoNuevo + (abono.getMonto() == null ? 0 : abono.getMonto());
        String mensaje = "✅ ABONO REGISTRADO\n\nHola, " + nombre(credito.getCliente()) + ".\n\n" +
                "Tu abono quedó registrado correctamente.\n\n" +
                "💳 Crédito: " + valor(credito.getFolio(), "#" + credito.getIdCredito()) + "\n" +
                "💵 Monto abonado: $" + dinero(abono.getMonto()) + "\n" +
                "📉 Saldo anterior: $" + dinero(saldoAnterior) + "\n" +
                "📊 Saldo actual: $" + dinero(saldoNuevo) + "\n" +
                "📅 Fecha: " + abono.getFecha().format(DATE) + "\n\n" +
                (saldoNuevo <= 0.01 ? "🎉 ¡Felicidades, tu crédito ha quedado liquidado!" : "Gracias por tu pago.");
        enviarUnaVez(telefonoCliente(credito.getCliente()), "ABONO_REGISTRADO", "abono:" + event.idAbono(), mensaje);
    }

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarVentaCancelada(VentaCanceladaEvent event) {
        Venta venta = ventaRepository.findById(event.idVenta()).orElse(null);
        if (venta == null || venta.getCliente() == null) return;
        String mensaje = "⚠️ VENTA CANCELADA\n\nHola, " + nombre(venta.getCliente()) + ".\n\n" +
                "La venta #" + venta.getIdVenta() + " fue cancelada correctamente.\n" +
                "Fecha: " + (venta.getFecha() == null ? "-" : venta.getFecha().format(DATE)) + "\n" +
                "Motivo: " + valor(venta.getMotivoCancelacion(), "Sin motivo especificado") +
                "\n\nSi realizaste un pago, comunícate con nosotros para revisar la devolución o aplicación correspondiente.";
        enviarUnaVez(telefonoCliente(venta.getCliente()), "VENTA_CANCELADA", "venta:" + event.idVenta(), mensaje);
    }

    @Override
    @Async("messagingExecutor")
    @Transactional
    public void notificarAutorizacion(String tipo, String referencia, String detalle, String codigo, String solicitante) {
        String mensaje = "🔐 AUTORIZACIÓN ADMINISTRATIVA\n\nTipo: " + tipo + "\nReferencia: " + referencia +
                "\nSolicitante: " + valor(solicitante, "No disponible") + "\nDetalle: " + valor(detalle, "Sin detalle") +
                "\n\nCódigo: " + codigo + "\nVigencia: 10 minutos.";
        for (Persona admin : personaRepository.findByRolNombreIgnoreCaseAndActivaTrue("ADMINISTRADOR")) {
            enviar(admin.getTelefono(), "AUTORIZACION", referencia, mensaje);
        }
    }

    @Override
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("messagingExecutor")
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void notificarSolicitudCredito(SolicitudCreditoCreadaEvent event) {
        SolicitudCredito solicitud = solicitudRepository.findById(event.idSolicitud()).orElse(null);
        if (solicitud == null) return;
        if (solicitud.getSolicitante() != null && solicitud.getSolicitante().getRol() != null
                && "ADMINISTRADOR".equalsIgnoreCase(solicitud.getSolicitante().getRol().getNombre())) return;
        boolean aumento = "AUMENTO_LINEA".equals(solicitud.getTipoSolicitud());
        String mensaje = "📋 " + (aumento ? "NUEVA SOLICITUD DE AUMENTO DE LÍNEA" : "NUEVA SOLICITUD DE CRÉDITO") + "\n\n" +
                "Solicitud: #" + solicitud.getIdSolicitud() + "\n" +
                "Cliente: " + nombre(solicitud.getCliente()) + "\n" +
                (aumento ? "Límite anterior: $" + dinero(solicitud.getLimiteAnterior()) + "\nNuevo límite: $" + dinero(solicitud.getMontoSolicitado()) + "\n" : "Monto solicitado: $" + dinero(solicitud.getMontoSolicitado()) + "\nMonto sugerido: $" + dinero(solicitud.getMontoSugerido()) + "\n") +
                "Solicitante: " + nombre(solicitud.getSolicitante()) + "\n" +
                "Fecha: " + solicitud.getFechaSolicitud().format(DATE) + "\n\n" +
                "⚠️ Requiere revisión en Autorizaciones.";
        for (Persona admin : personaRepository.findByRolNombreIgnoreCaseAndActivaTrue("ADMINISTRADOR")) {
            String referencia = "solicitud:" + solicitud.getIdSolicitud() + ":admin:" + admin.getIdPersona();
            if (!mensajeRepository.existsByTipoAndReferenciaAndEstadoIn("SOLICITUD_CREDITO", referencia,
                    List.of("PENDIENTE", "ENVIADO", "DESHABILITADO"))) {
                enviar(admin.getTelefono(), "SOLICITUD_CREDITO", referencia, mensaje);
            }
        }
    }

    @Override
    // Revisa cada media hora para recuperar el itinerario si el servidor
    // estaba apagado a las 08:00 o si el proveedor falló durante el primer intento.
    @Scheduled(cron = "0 0,30 * * * *", zone = "${wasender.time-zone:America/Mexico_City}")
    @Async("messagingExecutor")
    @Transactional
    public void enviarItinerarios() {
        LocalDate hoy = LocalDate.now(ZoneId.of(timeZone));
        LocalDateTime limite = hoy.plusDays(1).atStartOfDay();
        int orden = 0;
        int programados = 0;
        // El itinerario debe enviarse a las 08:00. Si el servidor estaba apagado
        // y la revisión ocurre después, el mensaje queda vencido y se recupera
        // inmediatamente mediante procesarColaProgramada().
        LocalDateTime base = hoy.atTime(8, 0);
        for (Persona cobrador : creditoRepository.findCobradoresActivos()) {
            List<ParcialidadCredito> items = parcialidadRepository.findPendientesParaItinerario(cobrador.getIdPersona(), limite);
            if (!items.isEmpty()) {
                String referencia = "cobrador:" + cobrador.getIdPersona() + ":" + hoy;
                if (!mensajeRepository.existsByTipoAndReferenciaAndEstadoIn("ITINERARIO", referencia, List.of("PENDIENTE", "ENVIADO"))) {
                    programar(cobrador.getTelefono(), "ITINERARIO", referencia,
                            mensajeItinerario(cobrador, items, hoy), base.plusMinutes(orden * 2L));
                    orden++;
                    programados++;
                }
            }
        }
        log.info("Revisión de itinerarios WhatsApp: fecha={}, programados={}", hoy, programados);
    }

    @Scheduled(fixedDelay = 10000)
    @Transactional
    public void procesarColaProgramada() {
        if (!enabled || apiToken == null || apiToken.isBlank()) return;
        mensajeRepository.findFirstByEstadoAndFechaProgramadaLessThanEqualOrderByFechaProgramadaAsc("PENDIENTE", LocalDateTime.now())
                .ifPresent(this::enviarRegistro);
    }

    private String mensajeCredito(Credito c, Persona cobrador) {
        Cliente cliente = c.getCliente(); Venta venta = c.getVenta();
        String productos = detalleRepository.findByVentaIdVenta(venta.getIdVenta()).stream()
                .map(d -> "- " + d.getCantidad() + " x " + valor(d.getProducto() == null ? d.getDescripcion() : d.getProducto().getNombre(), "Producto") + " ($" + dinero(d.getSubtotal()) + ")")
                .collect(Collectors.joining("\n"));
        String pagos = pagoRepository.findByVentaIdVenta(venta.getIdVenta()).stream()
                .map(p -> "- " + valor(p.getTipoPago() == null ? null : p.getTipoPago().getNombre(), "Pago") + ": $" + dinero(p.getMonto()))
                .collect(Collectors.joining("\n"));
        return "📋 NUEVO CRÉDITO ASIGNADO\n\nHola, " + nombre(cobrador) + ".\n\n👤 CLIENTE\n" + nombre(cliente) +
                "\n📍 Dirección: " + direccion(cliente) + "\n\n🧾 VENTA: #" + venta.getIdVenta() + "\n🛒 PRODUCTOS\n" +
                valor(productos, "Sin productos") + "\n\n💳 MÉTODOS DE PAGO\n" + valor(pagos, "Sin pago inicial") +
                "\n\n💰 TOTAL A FINANCIAR: $" + dinero(c.getCapitalFinanciado() == null ? c.getMontoOriginal() : c.getCapitalFinanciado()) +
                "\n📝 Nota: " + valor(venta.getNota(), "Sin nota") + "\n\n⚠️ FAVOR DE COMUNICARSE LO ANTES POSIBLE CON EL CLIENTE.";
    }

    private String mensajeItinerario(Persona cobrador, List<ParcialidadCredito> items, LocalDate hoy) {
        StringBuilder s = new StringBuilder("🗓️ ITINERARIO DE COBRANZA\n\nHola, ").append(nombre(cobrador)).append(".\n\n");
        appendAgenda(s, "✅ COBROS DE HOY", items.stream().filter(p -> !p.getFechaVencimiento().toLocalDate().isBefore(hoy)).toList(), false);
        appendAgenda(s, "⚠️ COBROS ATRASADOS", items.stream().filter(p -> p.getFechaVencimiento().toLocalDate().isBefore(hoy)).toList(), true);
        return s.toString();
    }

    private void appendAgenda(StringBuilder s, String title, List<ParcialidadCredito> items, boolean overdue) {
        if (items.isEmpty()) return;
        s.append(title).append("\n\n");
        for (ParcialidadCredito p : items) {
            Credito c = p.getCredito();
            double amount = (p.getCapitalProgramado() == null ? 0 : p.getCapitalProgramado()) + (p.getInteresProgramado() == null ? 0 : p.getInteresProgramado());
            s.append("• Crédito: ").append(valor(c.getFolio(), "#" + c.getIdCredito())).append("\n  Cliente: ").append(nombre(c.getCliente()))
                    .append("\n  Abono: $").append(dinero(amount)).append("\n  Estado: ").append(overdue ? "ATRASADO" : "NORMAL")
                    .append("\n  Vencimiento: ").append(p.getFechaVencimiento().format(DATE)).append("\n  Dirección: ").append(direccion(c.getCliente())).append("\n\n");
        }
    }

    private void enviar(String telefono, String tipo, String referencia, String texto) {
        MensajeWhatsApp m = mensajeRepository.save(MensajeWhatsApp.builder().tipo(tipo).referencia(referencia)
                .destinatario(normalizar(telefono)).mensaje(texto).estado("PENDIENTE").intentos(0).fechaCreacion(LocalDateTime.now()).build());
        enviarRegistro(m);
    }

    private void enviarUnaVez(String telefono, String tipo, String referencia, String texto) {
        if (mensajeRepository.existsByTipoAndReferenciaAndEstadoIn(tipo, referencia,
                List.of("PENDIENTE", "ENVIADO", "DESHABILITADO"))) return;
        enviar(telefono, tipo, referencia, texto);
    }

    private void programar(String telefono, String tipo, String referencia, String texto, LocalDateTime fechaProgramada) {
        MensajeWhatsApp m = mensajeRepository.save(MensajeWhatsApp.builder().tipo(tipo).referencia(referencia)
                .destinatario(normalizar(telefono)).mensaje(texto).estado("PENDIENTE").intentos(0)
                .fechaCreacion(LocalDateTime.now()).fechaProgramada(fechaProgramada).build());
        if (!enabled || apiToken == null || apiToken.isBlank()) {
            m.setEstado("DESHABILITADO");
            mensajeRepository.save(m);
        }
    }

    private void enviarRegistro(MensajeWhatsApp m) {
        if (!enabled || apiToken == null || apiToken.isBlank()) {
            m.setEstado("DESHABILITADO"); m.setDetalleError(!enabled ? "WASENDER_ENABLED está desactivado" : "WASENDER_API_TOKEN vacío"); mensajeRepository.save(m);
            log.warn("WhatsApp no enviado: id={}, tipo={}, estado={}, enabled={}, tokenConfigurado={}", m.getIdMensaje(), m.getTipo(), m.getEstado(), enabled, apiToken != null && !apiToken.isBlank());
            return;
        }
        if (m.getDestinatario() == null) { m.setEstado("ERROR"); m.setDetalleError("Teléfono no válido"); mensajeRepository.save(m); log.warn("WhatsApp no enviado por teléfono inválido: id={}, tipo={}", m.getIdMensaje(), m.getTipo()); return; }
        RestClientException last = null;
        for (int i = 1; i <= 3; i++) {
            try {
                m.setIntentos(i);
                restClient.post().uri(apiUrl.replaceAll("/$", "") + "/send-message").header("Authorization", "Bearer " + apiToken)
                        .body(Map.of("to", m.getDestinatario(), "text", m.getMensaje())).retrieve().toBodilessEntity();
                m.setEstado("ENVIADO"); m.setFechaEnvio(LocalDateTime.now()); m.setDetalleError(null); mensajeRepository.save(m); log.info("WhatsApp enviado: id={}, tipo={}, destinatario={}", m.getIdMensaje(), m.getTipo(), m.getDestinatario()); return;
            } catch (RestClientException ex) {
                last = ex;
                if (i < 3) try { Thread.sleep(1000L * i); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); break; }
            }
        }
        m.setEstado("ERROR"); m.setDetalleError(last == null ? "Error desconocido" : last.getMessage()); mensajeRepository.save(m);
        log.error("WhatsApp falló después de {} intentos: id={}, tipo={}, destinatario={}, detalle={}", m.getIntentos(), m.getIdMensaje(), m.getTipo(), m.getDestinatario(), m.getDetalleError());
    }

    private String normalizar(String phone) {
        if (phone == null || phone.isBlank()) return null;
        String d = phone.replaceAll("\\D", "");
        if (d.startsWith("00")) d = d.substring(2);
        if ((d.startsWith("044") || d.startsWith("045")) && d.length() == 13) d = d.substring(3);
        if (d.startsWith("01") && d.length() == 12) d = d.substring(2);
        if (d.length() == 10) d = countryCode + d;
        return d.length() >= 10 ? "+" + d : null;
    }
    private String nombre(Persona p) { return p == null ? "Sin nombre" : nombre(p.getNombre(), p.getApellido()); }
    private String nombre(Cliente c) { return c == null ? "Sin cliente" : nombre(c.getNombre(), c.getApellidoPaterno()); }
    private String telefonoCliente(Cliente c) { return c == null ? null : valor(c.getWhatsapp(), c.getTelefono()); }
    private String nombre(String a, String b) { return valor(a, "") + (b == null || b.isBlank() ? "" : " " + b); }
    private String direccion(Cliente c) { if (c == null) return "Sin dirección"; if (c.getDireccion() != null && !c.getDireccion().isBlank()) return c.getDireccion(); return String.join(", ", Arrays.asList(c.getCalle(), c.getNumExt(), c.getNumInt(), c.getColonia(), c.getMunicipio(), c.getEstado(), c.getCp()).stream().filter(v -> v != null && !v.isBlank()).toList()); }
    private String dinero(Double v) { return NumberFormat.getNumberInstance(Locale.US).format(v == null ? 0 : v); }
    private String valor(String v, String fallback) { return v == null || v.isBlank() ? fallback : v; }
}
