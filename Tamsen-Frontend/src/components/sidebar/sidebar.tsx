/* eslint-disable react-hooks/exhaustive-deps */

import { OverlayScrollbarsComponent } from "overlayscrollbars-react";
import "overlayscrollbars/overlayscrollbars.css";
import React, { useCallback, useEffect, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { setExpandMenu, setHiddenLayout, setMobileSidebar } from "../../core/redux/sidebarSlice";
import { useAppDispatch, useAppSelector } from "../../core/redux/store";
import { updateTheme } from "../../core/redux/themeSlice";
import { SidebarData } from "./sidebarData";
// Logo
import { useTranslation } from "react-i18next";
import { useModuleAccess } from "../../core/rbac/useModuleAccess";
import ClamotagLogo from "../../assets/img/clamotagLogo/clamotag-Darkmode.png";
import { all_routes } from "../../routes/all_routes";

// Define SidebarMenuItem type if not already defined
interface SidebarMenuItem {
  label: string;
  link: string;
  submenu?: boolean;
  icon?: string;
  submenuItems?: SidebarMenuItem[];
  relatedRoutes?: string[];
  count?: number; // Added count property
}

const Sidebar = () => {
  const Location = useLocation();
  const pathname = Location.pathname;
  const [subsidebar, setSubsidebar] = useState("");
  // Track open state for each menu by label
  const [openMenus, setOpenMenus] = useState<Record<string, boolean>>({});
  const dispatch = useAppDispatch();
  const { t } = useTranslation();

  // Module Based filtered sidebardata

  const access = useModuleAccess();
  const userType = useAppSelector((state) => state.auth.user?.userType);
  const isMasterAdmin = userType === "MASTERADMIN";

  // Master-only admin items (Tenant Management, Module Management, Hierarchy
  // Overview) are server-restricted to MASTERADMIN; hide them for tenant users
  // instead of showing menu entries that always fail with 403.
  const MASTERADMIN_ONLY_LINKS = [
    all_routes.tenant,
    all_routes.moduleManagement,
    all_routes.hierarchyOverview,
    all_routes.activeUnitsReport,
  ];

  const filterMasterAdminOnlyItems = (items: SidebarMenuItem[]): SidebarMenuItem[] =>
    items
      .filter((item) => !item.link || (
        !MASTERADMIN_ONLY_LINKS.includes(item.link) &&
        (item.link !== all_routes.reportLocationConfig || userType === "SUPERADMIN")
      ))
      .map((item) => ({
        ...item,
        submenuItems: item.submenuItems
          ? filterMasterAdminOnlyItems(item.submenuItems)
          : item.submenuItems,
      }));

  const visibleSidebarData = SidebarData.filter((section) => {
    if (!section.module) {
      return true;
    }

    return access.canView(section.module);
  }).map((section) => {
    if (!section.submenuItems?.length || isMasterAdmin) return section;
    const filteredItems = filterMasterAdminOnlyItems(section.submenuItems as SidebarMenuItem[]);
    return { ...section, submenuItems: filteredItems };
  });
  // -------------------
  // Utility: Recursively check if a menu item or any of its children is active
  const isMenuItemActive = useCallback((item: SidebarMenuItem, pathname: string): boolean => {
    if (item.link && item.link !== "#" && item.link === pathname) return true;
    if (
      item.relatedRoutes?.some((route) => {
        const baseRoute = route.split("/:")[0];
        return pathname.startsWith(baseRoute);
      })
    ) {
      return true;
    }
    if (item.relatedRoutes && item.relatedRoutes.includes(pathname)) return true;
    if (item.submenuItems && item.submenuItems.length > 0) {
      return item.submenuItems.some((child) => isMenuItemActive(child, pathname));
    }
    return false;
  }, []);

  // On mount or pathname change, auto-open submenus with an active link
  useEffect(() => {
    const newOpenMenus: Record<string, boolean> = {};
    (visibleSidebarData as { submenuItems: SidebarMenuItem[] }[]).forEach((mainLabel) => {
      mainLabel.submenuItems?.forEach((title: SidebarMenuItem) => {
        if (isMenuItemActive(title, pathname)) {
          newOpenMenus[title.label] = true;
        }
      });
    });
    setOpenMenus(newOpenMenus); // <-- Reset instead of merging
  }, [pathname, isMenuItemActive]);

  // Memoize handler functions
  const handleMenuToggle = useCallback((label: string) => {
    setOpenMenus((prev) => ({ ...prev, [label]: !prev[label] }));
  }, []);

  const toggleSubsidebar = useCallback((subitem: any) => {
    setSubsidebar((prev) => (subitem === prev ? "" : subitem));
  }, []);

  const handleClick = useCallback(
    (label: any) => {
      handleMenuToggle(label);
    },
    [handleMenuToggle],
  );

  const navigate = useNavigate();
  const themeSettings = useAppSelector((state) => state.theme.themeSettings);

  const onMouseEnter = useCallback(() => {
    dispatch(setExpandMenu(true));
  }, [dispatch]);

  const onMouseLeave = useCallback(() => {
    dispatch(setExpandMenu(false));
  }, [dispatch]);

  const handleMiniSidebar = useCallback(() => {
    // If we're in hidden mode and sidebar is visible, hide it
    if (themeSettings["data-layout"] === "hidden") {
      dispatch(setHiddenLayout(false));
      return;
    }

    const rootElement = document.documentElement;
    const isMini = rootElement.getAttribute("data-layout") === "mini";
    const updatedLayout = isMini ? "default" : "mini";
    dispatch(
      updateTheme({
        "data-layout": updatedLayout,
      }),
    );
    if (isMini) {
      rootElement.classList.remove("mini-sidebar");
    } else {
      rootElement.classList.add("mini-sidebar");
    }
  }, [dispatch, themeSettings]);

  // Mobile close Button
  const mobileSidebar = useAppSelector((state) => state.sidebarSlice.mobileSidebar);
  const toggleMobileSidebar = useCallback(() => {
    dispatch(setMobileSidebar(!mobileSidebar));
  }, [dispatch, mobileSidebar]);

  const handleLayoutClick = useCallback(
    (layout: string) => {
      const layoutSettings: any = {
        "data-layout": "default",
        dir: "ltr",
      };
      switch (layout) {
        case "Default":
          layoutSettings["data-layout"] = "default";
          break;
        case "Hidden":
          layoutSettings["data-layout"] = "hidden";
          dispatch(setHiddenLayout(true));
          break;
        case "Mini":
          layoutSettings["data-layout"] = "mini";
          break;
        case "Hover View":
          layoutSettings["data-layout"] = "hoverview";
          break;
        case "Full Width":
          layoutSettings["data-layout"] = "full-width";
          break;
        case "Dark":
          layoutSettings["data-bs-theme"] = "dark";
          break;
        case "RTL":
          layoutSettings.dir = "rtl";
          break;
        default:
          break;
      }
      dispatch(updateTheme(layoutSettings));
      navigate("/dashboard");
    },
    [dispatch, navigate],
  );

  useEffect(() => {
    const rootElement: any = document.documentElement;
    Object.entries(themeSettings).forEach(([key, value]) => {
      rootElement.setAttribute(key, value);
    });

    // Only handle mini-sidebar class if not in hidden mode
    if (themeSettings["data-layout"] === "hidden") {
      rootElement.classList.remove("mini-sidebar");
    } else if (themeSettings["data-layout"] === "mini") {
      rootElement.classList.add("mini-sidebar");
    } else {
      rootElement.classList.remove("mini-sidebar");
    }
  }, [
    themeSettings["data-bs-theme"],
    themeSettings["dir"],
    themeSettings["data-layout"],
    themeSettings["data-sidebar"],
    themeSettings["data-color"],
    themeSettings["data-topbar"],
    themeSettings["data-size"],
    themeSettings["data-width"],
    themeSettings["data-sidebarbg"],
  ]); // Depend on all relevant theme settings

  return (
    <>
      {/* Sidenav Menu Start */}
      <div className="sidebar" id="sidebar" tabIndex={-1} onMouseEnter={onMouseEnter} onMouseLeave={onMouseLeave}>
        {/* LOGO */}
        <div className="sidebar-logo">
          <div>
            <Link className="logo " to={all_routes.dashboard}>
              <img
                
                src={ClamotagLogo}
                alt="Logo"
                className="img-fluid"
                style={{ maxHeight: "55px",scale:1.6 ,translate:"30px -5px"}}
              />
            </Link>

            <Link className="logo-small" to={all_routes.dashboard}>
              <img src={ClamotagLogo} alt="Logo" style={{ width: "40px" }} />
            </Link>

            <Link className="dark-logo" to={all_routes.dashboard}>
         
              <img
                src={ClamotagLogo}
                alt="Logo"
                className="img-fluid"
                style={{ maxHeight: "45px" }}
              />
            </Link>
          </div>

          {/* Arrow Button */}
          <button
            onClick={handleMiniSidebar}
            className="sidenav-toggle-btn btn border-0 p-0 active"
            id="toggle_btn"
            type="button"
          >
            <i className="ti ti-arrow-bar-to-right"></i>
          </button>

          {/* Mobile Close Button */}
          <button className="sidebar-close" onClick={toggleMobileSidebar} type="button">
            <i className="ti ti-x fs-3  align-middle-x "></i>
          </button>
        </div>
        {/* LOGO */}
        {/* Sidenav Menu */}
        <div className="sidebar-inner" data-simplebar="">
          <OverlayScrollbarsComponent style={{ height: "100%", width: "100%" }}>
            <div id="sidebar-menu" className="sidebar-menu">
              <ul>
                {visibleSidebarData?.map((mainLabel, index) => (
                  <React.Fragment key={`main-${index}`}>
                    <li className="menu-title">
                      <span>{`${mainLabel?.title}`}</span>
                    </li>
                    {(mainLabel?.submenuItems as SidebarMenuItem[])?.map((title, i) => {
                      const isActive = isMenuItemActive(title, Location.pathname);
                      const isMenuOpen = openMenus[title.label] || false;
                      return (
                        <li className="submenu" key={`title-${i}`}>
                          <Link
                            to={title?.submenu ? "#" : title?.link}
                            onClick={() => {
                              handleClick(title?.label);
                              if (mainLabel?.title === "Layout") {
                                handleLayoutClick(title?.label);
                              }
                            }}
                            className={`${isActive ? "active" : ""} ${isMenuOpen ? "subdrop" : ""}`}
                            tabIndex={0}
                          >
                            <i className={`ti ti-${title.icon}`}></i>
                            <span>{t(`${title?.label}`)}</span>
                            {title.label === "Changelog" && (
                              <span className="badge badge-sm bg-success fs-12" style={{ marginLeft: 8 }}>
                                v1.0.5
                              </span>
                            )}
                            {title?.count && <span className="count">{title.count}</span>}
                            {title?.submenu && <span className="menu-arrow"></span>}
                          </Link>
                          {title?.submenu && (
                            <ul
                              style={{
                                display: isMenuOpen ? "block" : "none",
                              }}
                            >
                              {(title?.submenuItems as SidebarMenuItem[])?.map((item, j) => {
                                const isSubActive = isMenuItemActive(item, Location.pathname);

                                return (
                                  <li
                                    className={`${item?.submenuItems ? "submenu submenu-two" : ""} `}
                                    key={`item-${j}`}
                                  >
                                    <Link
                                      to={item?.submenu ? "#" : item?.link}
                                      className={`${isSubActive ? "active subdrop" : ""} ${subsidebar === item?.label ? "subdrop" : ""}`}
                                      onClick={() => {
                                        toggleSubsidebar(item?.label);
                                        if (title?.label === "Layouts") {
                                          handleLayoutClick(item?.label);
                                        }
                                      }}
                                      tabIndex={0}
                                    >
                                      {t(`${item?.label}`)}
                                      {item?.submenu && <span className="menu-arrow custome-menu"></span>}
                                    </Link>
                                    {item?.submenuItems && (
                                      <ul
                                        style={{
                                          display: subsidebar === item?.label ? "block" : "none",
                                        }}
                                      >
                                        {(item?.submenuItems as SidebarMenuItem[])?.map((items, k) => {
                                          const isSubSubActive = isMenuItemActive(items, Location.pathname);
                                          return (
                                            <li key={`submenu-item-${k}`}>
                                              <Link
                                                to={items?.submenu ? "#" : items?.link}
                                                className={`${isSubSubActive ? "active" : ""}`}
                                                tabIndex={0}
                                              >
                                                {t(`${items?.label}`)}
                                              </Link>
                                            </li>
                                          );
                                        })}
                                      </ul>
                                    )}
                                  </li>
                                );
                              })}
                            </ul>
                          )}
                        </li>
                      );
                    })}
                  </React.Fragment>
                ))}
              </ul>
            </div>
          </OverlayScrollbarsComponent>
        </div>
      </div>
      {/* Sidenav Menu End */}
    </>
  );
};

export default React.memo(Sidebar);
