package com.bcsystems.bonds.repository;
import com.bcsystems.bonds.domain.PrestamoEmpleado; import com.bcsystems.bonds.domain.en.EstadoPrestamo; import org.springframework.data.jpa.repository.JpaRepository; import java.util.*;
public interface PrestamoEmpleadoRepository extends JpaRepository<PrestamoEmpleado,Long>{ List<PrestamoEmpleado> findByPersonaIdPersonaAndEstado(Integer id,EstadoPrestamo e); }

