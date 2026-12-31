package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.authorization.catalog.AccessRole;
import com.erg.ergspringboot.authorization.catalog.PermissionUmbrellas;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Button;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Screen;
import com.erg.ergspringboot.authorization.catalog.ScreenCatalog.Widget;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ButtonView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MyAccess;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.MyRoutes;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.OpenRoute;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.ScreenView;
import com.erg.ergspringboot.authorization.internal.access.AccessViews.WidgetView;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Screens, buttons and charts: which roles reach each, and which of them the caller reaches. */
@Service
public class AccessScreens {

    private final AccessRoles roles;

    AccessScreens(AccessRoles roles) {
        this.roles = roles;
    }

    @Transactional(readOnly = true)
    public List<ScreenView> all(String tenantId) {
        List<AccessRole> all = roles.list(tenantId);
        return ScreenCatalog.all().stream().map(screen -> new ScreenView(screen.portal().name(), screen.portal().label(),
                screen.group(), screen.code(), screen.label(), screen.path(), screen.open(),
                labels(all, role -> screen.openTo(role.permissions())),
                screen.buttons().stream().map(button -> new ButtonView(button.code(), button.label(), button.permission(),
                        labels(all, role -> reaches(role, screen, button.permission())))).toList(),
                screen.widgets().stream().map(widget -> new WidgetView(widget.code(), widget.label(), widget.permission(),
                        widget.dataClass(), labels(all, role -> reaches(role, screen, widget.permission())))).toList())).toList();
    }

    /** {@code held}: the caller's own permissions; names covered by a wider one are listed too, so the client compares names only. */
    public MyAccess mine(Collection<String> held) {
        Set<String> permissions = PermissionUmbrellas.expand(new TreeSet<>(held));
        List<String> screens = new ArrayList<>();
        Map<String, List<String>> buttons = new LinkedHashMap<>();
        List<String> widgets = new ArrayList<>();
        List<OpenRoute> allowed = new ArrayList<>();
        for (Screen screen : ScreenCatalog.openTo(permissions)) {
            screens.add(screen.code());
            allowed.add(new OpenRoute(screen.code(), screen.portal().name(), screen.path()));
            buttons.put(screen.code(), screen.buttons().stream()
                    .filter(button -> PermissionUmbrellas.holds(permissions, button.permission())).map(Button::code).toList());
            screen.widgets().stream().filter(widget -> PermissionUmbrellas.holds(permissions, widget.permission()))
                    .map(Widget::code).forEach(widgets::add);
        }
        return new MyAccess(List.copyOf(permissions), screens, buttons, widgets,
                new MyRoutes(allowed, ScreenCatalog.knownPaths()));
    }

    private static boolean reaches(AccessRole role, Screen screen, String permission) {
        return screen.openTo(role.permissions()) && PermissionUmbrellas.holds(role.permissions(), permission);
    }

    private static List<String> labels(List<AccessRole> roles, Predicate<AccessRole> reach) {
        return roles.stream().filter(reach).map(AccessRole::label).toList();
    }
}
