const API_BASE_URL = window.SMARTEDU_API_BASE_URL || (location.protocol === "file:" || (["localhost", "127.0.0.1"].includes(location.hostname) && location.port !== "8080") ? "http://localhost:8080" : location.origin);
const accessToken = authStore.getItem("smartedu_access_token");
let sessionUser = null;
try { sessionUser = JSON.parse(authStore.getItem("smartedu_user") || "null"); } catch (_) {}

let accounts = [];
let roles = [];
let courses = [];
let sections = [];
let semesters = [];
let rooms = [];
let prerequisiteRelations = [];
let activityLogs = [];
let aiLogs = [];
let currentPage = 1;
let editingAccountId = null;
let editingCourseItemId = null;
let editingCourseItemType = null;
let activeCourseSubTab = "catalog";
let selectedPrerequisiteId = null;
let editingPrerequisiteId = null;
let activeLogTab = "activities";
let selectedExcelFile = null;
let selectedSectionExcelFile = null;
let toastTimer;
let accountSearchTimer;
let courseSearchTimer;

const statusMeta = {
  ACTIVE: { label: "Hoạt động", cls: "st-active" },
  LOCKED: { label: "Đã khóa", cls: "st-locked" },
  PENDING: { label: "Chờ xác thực", cls: "st-pending" }
};

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, char => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[char]));
}

function formatDate(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? escapeHtml(value) : date.toLocaleDateString("vi-VN");
}

function formatDateTime(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? escapeHtml(value) : date.toLocaleString("vi-VN");
}

async function adminApi(path, options = {}) {
  if (!accessToken || !sessionUser || sessionUser.role !== "ADMIN") {
    authStore.removeItem("smartedu_access_token");
    authStore.removeItem("smartedu_user");
    window.location.replace("super_index.html");
    throw new Error("Vui lòng đăng nhập bằng tài khoản quản trị.");
  }

  const headers = new Headers(options.headers || {});
  headers.set("Authorization", `Bearer ${accessToken}`);
  if (options.body && !(options.body instanceof FormData)) headers.set("Content-Type", "application/json");

  let response;
  try {
    response = await fetch(API_BASE_URL + path, { ...options, headers });
  } catch (_) {
    throw new Error("Không kết nối được Backend. Hãy kiểm tra dịch vụ và cấu hình API.");
  }

  const payload = await response.json().catch(() => ({}));
  if (response.status === 401) {
    authStore.removeItem("smartedu_access_token");
    authStore.removeItem("smartedu_user");
    window.location.replace("super_index.html");
  }
  if (!response.ok || payload.success === false) {
    throw new Error(payload.message || `Yêu cầu thất bại (${response.status}).`);
  }
  return payload;
}

async function adminDownload(path, filename) {
  if (!accessToken || !sessionUser || sessionUser.role !== "ADMIN") {
    authStore.removeItem("smartedu_access_token");
    authStore.removeItem("smartedu_user");
    window.location.replace("super_index.html");
    throw new Error("Vui lòng đăng nhập bằng tài khoản quản trị.");
  }
  let response;
  try {
    response = await fetch(API_BASE_URL + path, { headers: { Authorization: `Bearer ${accessToken}` } });
  } catch (_) {
    throw new Error("Không kết nối được Backend. Hãy kiểm tra dịch vụ và cấu hình API.");
  }
  if (!response.ok) {
    const payload = await response.json().catch(() => ({}));
    if (response.status === 401) {
      authStore.removeItem("smartedu_access_token");
      authStore.removeItem("smartedu_user");
      window.location.replace("super_index.html");
    }
    throw new Error(payload.message || `Không tải được file mẫu (${response.status}).`);
  }
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function showToast(message) {
  const element = document.getElementById("toast");
  if (!element) return;
  element.textContent = message;
  element.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => element.classList.remove("show"), 3200);
}

function openModal(id) { document.getElementById(id)?.classList.add("open"); }
function closeModal(id) { document.getElementById(id)?.classList.remove("open"); }

document.querySelectorAll(".overlay").forEach(overlay => overlay.addEventListener("click", event => {
  if (event.target === overlay) overlay.classList.remove("open");
}));

function switchPage(pageId, push = true) {
  if (!document.getElementById(`page-${pageId}`)) pageId = "overview";
  document.querySelectorAll("#nav button").forEach(button => button.classList.toggle("active", button.dataset.page === pageId));
  document.getElementById("helpSettingsNavBtn")?.classList.toggle("active", pageId === "settings");
  document.querySelectorAll(".page").forEach(page => page.classList.toggle("active", page.id === `page-${pageId}`));
  document.querySelector(".content")?.scrollTo({ top: 0 });
  const currentHash = (location.hash || "").slice(1);
  if (currentHash !== pageId) {
    const method = push ? "pushState" : "replaceState";
    history[method]({ page: pageId }, "", `#${pageId}`);
  }
  if (pageId === "accounts") loadAccounts().catch(showApiError);
  if (pageId === "courses") loadAcademicData().catch(showApiError);
  if (pageId === "prerequisites") loadPrerequisites().catch(showApiError);
  if (pageId === "logs") loadLogs().catch(showApiError);
  if (pageId === "overview") loadDashboardSummary().catch(showApiError);
}

function showApiError(error) {
  showToast(error?.message || "Không thể tải dữ liệu từ máy chủ.");
}

function setTableMessage(tbodyId, colspan, message) {
  const tbody = document.getElementById(tbodyId);
  if (tbody) tbody.innerHTML = `<tr><td colspan="${colspan}" style="text-align:center;padding:36px;color:#8992a8">${escapeHtml(message)}</td></tr>`;
}

function roleName(code) {
  return roles.find(role => role.code === code)?.name || code || "—";
}

function renderRoleOptions() {
  const filter = document.getElementById("accRoleFilter");
  const selector = document.getElementById("inpRole");
  const selectedFilter = filter.value || "all";
  filter.innerHTML = `<option value="all">Tất cả vai trò</option>${roles.map(role => `<option value="${escapeHtml(role.code)}">${escapeHtml(role.name)}</option>`).join("")}`;
  filter.value = roles.some(role => role.code === selectedFilter) ? selectedFilter : "all";
  selector.innerHTML = roles.map(role => `<option value="${escapeHtml(role.code)}">${escapeHtml(role.name)}</option>`).join("");
}

async function loadAccounts() {
  if (!roles.length) {
    const roleResponse = await adminApi("/api/admin/users/roles");
    roles = roleResponse.data || [];
    renderRoleOptions();
  }
  const keyword = document.getElementById("accSearch").value.trim();
  const query = keyword ? `?keyword=${encodeURIComponent(keyword)}` : "";
  const response = await adminApi(`/api/admin/users${query}`);
  accounts = response.data || [];
  renderAccounts();
  updateAccountSummary();
  return accounts;
}

function filteredAccounts() {
  const roleCode = document.getElementById("accRoleFilter").value;
  const status = document.getElementById("accStatusFilter").value;
  return accounts.filter(account => (roleCode === "all" || account.roleCode === roleCode)
    && (status === "all" || account.accountStatus === status));
}

function renderAccounts() {
  const tbody = document.getElementById("accountsTbody");
  const filtered = filteredAccounts();
  if (!filtered.length) {
    setTableMessage("accountsTbody", 6, accounts.length ? "Không tìm thấy tài khoản phù hợp." : "Chưa có tài khoản trong cơ sở dữ liệu.");
    document.getElementById("tableSummary").textContent = "Hiển thị 0 tài khoản";
    document.getElementById("pagination").style.display = "none";
    return;
  }
  tbody.innerHTML = filtered.map(account => {
    const status = statusMeta[account.accountStatus] || statusMeta.PENDING;
    const initials = getInitials(account.fullName || account.email || "?");
    const lockLabel = account.accountStatus === "LOCKED" ? "Mở khóa tài khoản" : "Khóa tài khoản";
    const lockIcon = account.accountStatus === "LOCKED"
      ? `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5"/></svg>`
      : `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>`;
    const roleOptions = roles.map(role => `<option value="${escapeHtml(role.code)}" ${account.roleCode === role.code ? "selected" : ""}>${escapeHtml(role.name)}</option>`).join("");
    return `<tr>
      <td><div class="user-cell"><div class="u-avatar">${escapeHtml(initials)}</div><div><div class="u-name">${escapeHtml(account.fullName)}</div><div class="u-email">${escapeHtml(account.email)}</div></div></div></td>
      <td>${escapeHtml(account.studentCode || account.username || "—")}</td>
      <td><select class="role-select" aria-label="Vai trò ${escapeHtml(account.fullName)}" onchange="updateRole(${Number(account.id)}, this.value)">${roleOptions}</select></td>
      <td><span class="status-pill ${status.cls}">${status.label}</span></td>
      <td>${formatDate(account.createdAt)}</td>
      <td><div class="row-actions"><button class="btn-outline" type="button" onclick="openAccountDetail(${Number(account.id)})">Chi tiết</button><button class="act-icon-btn" type="button" title="${lockLabel}" aria-label="${lockLabel}" onclick="toggleLock(${Number(account.id)})">${lockIcon}</button><button class="act-icon-btn" type="button" title="Chỉnh sửa tài khoản" aria-label="Chỉnh sửa tài khoản" onclick="openEditAccount(${Number(account.id)})"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg></button>
        ${Number(account.id) === Number(sessionUser?.userId ?? sessionUser?.id) ? "" :
          `<button class="btn-danger-soft" type="button" aria-label="Xóa tài khoản ${escapeHtml(account.email)}" onclick="deleteAccount(${Number(account.id)}, this)">Xóa</button>`}
      </div></td>
    </tr>`;
  }).join("");
  document.getElementById("tableSummary").textContent = `Hiển thị ${filtered.length.toLocaleString("vi-VN")} trong ${accounts.length.toLocaleString("vi-VN")} tài khoản`;
  document.getElementById("pagination").style.display = "none";
}

function updateAccountSummary() {
  document.getElementById("quickAccountCount").textContent = `${accounts.length.toLocaleString("vi-VN")} tài khoản`;
}

async function loadDashboardSummary() {
  const response = await adminApi("/api/admin/dashboard/summary");
  const summary = response.data || {};
  document.getElementById("overviewTotalUsers").textContent = Number(summary.totalAccounts || 0).toLocaleString("vi-VN");
  document.getElementById("overviewUsersSub").textContent = `${Number(summary.activeAccounts || 0).toLocaleString("vi-VN")} hoạt động · ${Number(summary.pendingAccounts || 0).toLocaleString("vi-VN")} chờ xác thực`;
  document.getElementById("overviewStudentUsers").textContent = Number(summary.studentAccounts || 0).toLocaleString("vi-VN");
  document.getElementById("overviewStudentSub").textContent = `${Number(summary.pendingAccounts || 0).toLocaleString("vi-VN")} tài khoản đang chờ xác thực`;
  document.getElementById("overviewCourseCount").textContent = Number(summary.totalCourses || 0).toLocaleString("vi-VN");
  document.getElementById("overviewSectionCount").textContent = `${Number(summary.activeCourses || 0).toLocaleString("vi-VN")} đang hoạt động · ${Number(summary.totalSections || 0).toLocaleString("vi-VN")} lớp (${Number(summary.openSections || 0).toLocaleString("vi-VN")} còn chỗ)`;
  document.getElementById("overviewActivityCount").textContent = Number(summary.recordedActivities || 0).toLocaleString("vi-VN");
}

function getInitials(name) {
  const parts = String(name || "?").trim().split(/\s+/);
  return parts.length === 1 ? parts[0].slice(0, 2).toUpperCase() : (parts[parts.length - 2][0] + parts[parts.length - 1][0]).toUpperCase();
}

function updateAccountInList(updated) {
  accounts = accounts.map(account => account.id === updated.id ? updated : account);
  renderAccounts();
  updateAccountSummary();
}

function openAccountDetail(id) {
  const account = accounts.find(item => Number(item.id) === Number(id));
  if (!account) return;
  const fields = [
    ["Họ và tên", account.fullName], ["Email", account.email],
    ["Tên đăng nhập", account.username], ["Mã sinh viên / định danh", account.studentCode],
    ["Số điện thoại", account.phone], ["Vai trò", roleName(account.roleCode)],
    ["Trạng thái", statusMeta[account.accountStatus]?.label || account.accountStatus],
    ["Email xác thực", account.emailVerified ? "Đã xác thực" : account.adminApproved ? "Quản trị viên cấp · Miễn OTP" : "Chưa xác thực"],
    ["Ngày tạo", formatDateTime(account.createdAt)]
  ];
  document.getElementById("accountDetailContent").innerHTML = fields.map(([label, value]) =>
    `<div style="display:grid;grid-template-columns:150px 1fr;gap:12px;padding:10px 0;border-bottom:1px solid #edf0f5"><span style="color:#69738a">${escapeHtml(label)}</span><strong>${escapeHtml(value || "—")}</strong></div>`
  ).join("");
  openModal("accountDetailModal");
}

async function updateRole(id, roleCode) {
  try {
    const response = await adminApi(`/api/admin/users/${id}/role`, { method: "PATCH", body: JSON.stringify({ roleCode }) });
    updateAccountInList(response.data);
    showToast(`Đã cập nhật vai trò ${response.data.fullName}.`);
  } catch (error) {
    showApiError(error);
    renderAccounts();
  }
}

async function deleteAccount(id, button) {
  const account = accounts.find(item => item.id === id);
  if (!account || button.disabled) return;
  const message = "Xóa tài khoản " + account.fullName + " (" + account.email + ")?\n\n"
    + "Mọi phiên đăng nhập và mã OTP cũ sẽ bị hủy. Người dùng có thể đăng ký lại bằng email này "
    + "và nhận OTP mới. Tài khoản mới không kế thừa lịch sử học tập cũ.\n\n"
    + "Thao tác này không thể hoàn tác trong giao diện quản trị.";
  if (!window.confirm(message)) return;
  button.disabled = true;
  try {
    const response = await adminApi("/api/admin/users/" + id, { method: "DELETE" });
    accounts = accounts.filter(item => item.id !== id);
    renderAccounts();
    updateAccountSummary();
    showToast(response.message || "Đã xóa tài khoản.");
    loadDashboardSummary().catch(showApiError);
  } catch (error) {
    button.disabled = false;
    showApiError(error);
  }
}

async function toggleLock(id) {
  const account = accounts.find(item => item.id === id);
  if (!account) return;
  const nextStatus = account.accountStatus === "LOCKED"
    ? (account.emailVerified || account.adminApproved ? "ACTIVE" : "PENDING") : "LOCKED";
  try {
    const response = await adminApi(`/api/admin/users/${id}/status`, { method: "PATCH", body: JSON.stringify({ status: nextStatus }) });
    updateAccountInList(response.data);
    showToast(nextStatus === "LOCKED" ? `Đã khóa ${account.email}.` : `Đã mở khóa ${account.email}.`);
  } catch (error) {
    showApiError(error);
    renderAccounts();
  }
}

function setPage(page) { currentPage = page; }
function changePage(direction) { setPage(Math.max(1, currentPage + direction)); }

document.getElementById("accSearch").addEventListener("input", () => {
  clearTimeout(accountSearchTimer);
  accountSearchTimer = setTimeout(() => loadAccounts().catch(showApiError), 250);
});
document.getElementById("accRoleFilter").addEventListener("change", renderAccounts);
document.getElementById("accStatusFilter").addEventListener("change", renderAccounts);

document.getElementById("openAddAccountBtn").addEventListener("click", () => {
  editingAccountId = null;
  document.getElementById("modalTitle").textContent = "Thêm tài khoản mới";
  document.getElementById("submitModalBtn").textContent = "Tạo tài khoản";
  document.getElementById("accountForm").reset();
  document.getElementById("inpRole").value = roles[0]?.code || "";
  document.getElementById("inpUsername").readOnly = false;
  document.getElementById("inpPassword").required = true;
  document.getElementById("passwordFieldGroup").style.display = "block";
  document.getElementById("formErr").classList.remove("show");
  openModal("accountModal");
});

function openEditAccount(id) {
  const account = accounts.find(item => item.id === id);
  if (!account) return;
  editingAccountId = id;
  document.getElementById("modalTitle").textContent = "Cập nhật tài khoản";
  document.getElementById("submitModalBtn").textContent = "Lưu thay đổi";
  document.getElementById("inpName").value = account.fullName || "";
  document.getElementById("inpEmail").value = account.email || "";
  document.getElementById("inpUsername").value = account.username || "";
  document.getElementById("inpCode").value = account.studentCode || "";
  document.getElementById("inpRole").value = account.roleCode || "";
  document.getElementById("inpUsername").readOnly = false;
  document.getElementById("inpPassword").required = false;
  document.getElementById("inpPassword").value = "";
  document.getElementById("passwordFieldGroup").style.display = "none";
  document.getElementById("formErr").classList.remove("show");
  openModal("accountModal");
}

document.getElementById("inpEmail").addEventListener("input", () => {
  if (!editingAccountId && !document.getElementById("inpUsername").value.trim()) {
    document.getElementById("inpUsername").value = document.getElementById("inpEmail").value.trim().toLowerCase();
  }
});

document.getElementById("accountForm").addEventListener("submit", async event => {
  event.preventDefault();
  const fullName = document.getElementById("inpName").value.trim();
  const email = document.getElementById("inpEmail").value.trim();
  const username = document.getElementById("inpUsername").value.trim();
  const studentCode = document.getElementById("inpCode").value.trim();
  const roleCode = document.getElementById("inpRole").value;
  const formError = document.getElementById("formErr");
  try {
    if (editingAccountId) {
      const account = accounts.find(item => item.id === editingAccountId);
      const response = await adminApi(`/api/admin/users/${editingAccountId}`, {
        method: "PUT", body: JSON.stringify({ fullName, email, username, studentCode: studentCode || null })
      });
      let updated = response.data;
      if (roleCode && roleCode !== account.roleCode) {
        const roleResponse = await adminApi(`/api/admin/users/${editingAccountId}/role`, { method: "PATCH", body: JSON.stringify({ roleCode }) });
        updated = roleResponse.data;
      }
      updateAccountInList(updated);
      showToast(account.email.toLowerCase() !== email.toLowerCase()
        ? "Đã cập nhật email và gửi mã xác thực mới; tài khoản đang chờ xác thực."
        : `Đã cập nhật tài khoản ${updated.email}.`);
    } else {
      const password = document.getElementById("inpPassword").value;
      if (!fullName || !email.includes("@") || !username || password.length < 8 || !roleCode) {
        formError.classList.add("show");
        return;
      }
      const response = await adminApi("/api/admin/users", {
        method: "POST", body: JSON.stringify({ fullName, email, username, studentCode: studentCode || null, password, roleCode })
      });
      accounts.unshift(response.data);
      renderAccounts();
      updateAccountSummary();
      showToast(response.message || "Đã tạo tài khoản. Người dùng có thể đăng nhập ngay.");
    }
    closeModal("accountModal");
  } catch (error) {
    formError.textContent = error.message;
    formError.classList.add("show");
  }
});

function semesterLabel(semester) {
  return [semester.semesterName || semester.semesterCode, semester.academicYear].filter(Boolean).join(" · ");
}

function selectedSemesterId() { return document.getElementById("courseSemesterFilter").value || ""; }

function renderSemesterOptions() {
  const select = document.getElementById("courseSemesterFilter");
  const previous = select.value;
  select.innerHTML = `<option value="">Tất cả học kỳ</option>${semesters.map(semester => `<option value="${semester.id}">${escapeHtml(semesterLabel(semester))}</option>`).join("")}`;
  if (semesters.some(semester => String(semester.id) === previous)) select.value = previous;
  else if (semesters.length) {
    const activeSemester = semesters.find(semester => String(semester.semesterStatus || "").toUpperCase() === "ACTIVE");
    select.value = (activeSemester || semesters[0]).id;
  }
  const selected = semesters.find(item => String(item.id) === select.value);
  document.getElementById("quickSemesterLabel").textContent = selected ? semesterLabel(selected) : "Chưa có học kỳ";
  document.getElementById("sidebarSemTitle").textContent = selected ? semesterLabel(selected) : "Chưa có học kỳ";
}

async function loadAcademicData() {
  const semesterResponse = await adminApi("/api/admin/academic/semesters");
  semesters = semesterResponse.data || [];
  renderSemesterOptions();
  const roomPromise = adminApi("/api/admin/academic/rooms").then(response => { rooms = response.data || []; });
  await Promise.all([roomPromise, loadCoursesAndSections()]);
  populateClassEditors();
  updateOverviewAcademic();
  document.getElementById("databaseHealthDot").className = "status-dot dot-ok";
  document.getElementById("databaseHealthText").textContent = "Đọc dữ liệu thành công";
  document.getElementById("databaseHealthValue").textContent = "Đã kết nối";
}

async function loadCoursesAndSections() {
  const semesterId = selectedSemesterId();
  const query = new URLSearchParams();
  if (semesterId) query.set("semesterId", semesterId);
  const courseResponse = await adminApi(`/api/admin/academic/courses${query.size ? `?${query}` : ""}`);
  courses = courseResponse.data || [];
  if (semesterId) {
    const sectionResponse = await adminApi(`/api/admin/academic/sections?semesterId=${encodeURIComponent(semesterId)}`);
    sections = sectionResponse.data || [];
  } else {
    sections = [];
  }
  renderCoursesAndClasses();
  populateClassEditors();
  updateOverviewAcademic();
}

function updateOverviewAcademic() {
  document.getElementById("badgeCatalogCount").textContent = courses.length.toLocaleString("vi-VN");
  document.getElementById("badgeClassCount").textContent = sections.length.toLocaleString("vi-VN");
}

function formatMeeting(meetings) {
  if (!meetings?.length) return "Chưa xếp lịch";
  return meetings.map(meeting => `${weekdayLabel(meeting.weekday)}, tiết ${meeting.startPeriod}–${meeting.endPeriod}`).join("; ");
}

function weekdayLabel(day) { return Number(day) === 1 ? "Chủ nhật" : `Thứ ${day}`; }

function renderCoursesAndClasses() {
  const query = document.getElementById("courseSearchInput").value.trim().toLowerCase();
  const filteredCourses = courses.filter(course => !query || course.courseCode.toLowerCase().includes(query) || course.courseName.toLowerCase().includes(query));
  const catalogBody = document.getElementById("catalogTbody");
  catalogBody.innerHTML = filteredCourses.length ? filteredCourses.map(course => {
    const count = course.openSectionsCount ?? sections.filter(section => section.courseId === course.id).length;
    const status = course.isActive ? ["Đang hoạt động", "st-active"] : ["Ngừng hoạt động", "st-locked"];
    return `<tr><td class="code-bold">${escapeHtml(course.courseCode)}</td><td>${escapeHtml(course.courseName)}</td><td>${escapeHtml(course.credits ?? "—")}</td><td>${Number(count).toLocaleString("vi-VN")} lớp</td><td><span class="status-pill ${status[1]}">${status[0]}</span></td><td style="text-align:center;white-space:nowrap"><button class="act-icon-btn" type="button" title="Chỉnh sửa học phần" onclick="openManualCourseModal(${Number(course.id)})"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg></button><button class="btn-danger-soft" type="button" onclick="deleteCourse(${Number(course.id)})">Xóa</button></td></tr>`;
  }).join("") : `<tr><td colspan="6" style="text-align:center;padding:34px;color:#8992a8">${courses.length ? "Không tìm thấy học phần phù hợp." : "Chưa có học phần trong cơ sở dữ liệu."}</td></tr>`;

  const filteredSections = sections.filter(section => !query || section.sectionCode.toLowerCase().includes(query) || section.courseName.toLowerCase().includes(query) || (section.instructorName || "").toLowerCase().includes(query));
  document.getElementById("classesTbody").innerHTML = filteredSections.length ? filteredSections.map(section => {
    const meeting = section.meetings?.[0];
    const room = meeting ? [meeting.roomCode, meeting.roomName].filter(Boolean).join(" · ") : "—";
    const capacity = `${section.currentEnrollment ?? 0}/${section.maxCapacity ?? 0}`;
    return `<tr><td class="code-bold">${escapeHtml(section.sectionCode)}</td><td>${escapeHtml(section.courseCode)} · ${escapeHtml(section.courseName)}</td><td>${escapeHtml(formatMeeting(section.meetings))}</td><td>${escapeHtml(room)}</td><td>${escapeHtml(section.instructorName || "Chưa phân công")}</td><td>${escapeHtml(capacity)}</td><td style="text-align:center;white-space:nowrap"><button class="act-icon-btn" type="button" title="Chỉnh sửa lớp học phần" onclick="openManualCourseModal(${Number(section.id)})"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg></button><button class="btn-danger-soft" type="button" onclick="deleteSection(${Number(section.id)})">Xóa</button></td></tr>`;
  }).join("") : `<tr><td colspan="7" style="text-align:center;padding:34px;color:#8992a8">${selectedSemesterId() ? "Chưa có lớp học phần trong học kỳ này." : "Chọn học kỳ để xem các lớp học phần."}</td></tr>`;
}

document.querySelectorAll("#courseSubTabs .sub-tab-btn").forEach(button => button.addEventListener("click", () => {
  activeCourseSubTab = button.dataset.subtab;
  document.querySelectorAll("#courseSubTabs .sub-tab-btn").forEach(tab => tab.classList.toggle("active", tab === button));
  document.getElementById("catalogTableCard").style.display = activeCourseSubTab === "catalog" ? "block" : "none";
  document.getElementById("classesTableCard").style.display = activeCourseSubTab === "classes" ? "block" : "none";
  document.getElementById("sectionExcelActions").style.display = activeCourseSubTab === "classes" ? "flex" : "none";
  document.getElementById("openExcelModalBtn").style.display = activeCourseSubTab === "catalog" ? "inline-flex" : "none";
  document.getElementById("openManualCourseBtn").textContent = activeCourseSubTab === "catalog" ? "Thêm học phần" : "Thêm lớp học phần";
}));
document.getElementById("courseSearchInput").addEventListener("input", () => {
  clearTimeout(courseSearchTimer);
  courseSearchTimer = setTimeout(() => loadCoursesAndSections().catch(showApiError), 250);
});
document.getElementById("courseSemesterFilter").addEventListener("change", () => loadCoursesAndSections().catch(showApiError));
document.getElementById("downloadSectionsTemplateBtn").addEventListener("click", async () => {
  try {
    await adminDownload("/api/admin/academic/sections/template", "Mau_nhap_lop_hoc_phan.xlsx");
  } catch (error) { showApiError(error); }
});

document.getElementById("openSectionExcelModalBtn").addEventListener("click", () => {
  selectedSectionExcelFile = null;
  document.getElementById("sectionExcelFileInput").value = "";
  document.getElementById("sectionExcelResults").style.display = "none";
  document.getElementById("sectionExcelResults").replaceChildren();
  openModal("sectionExcelModal");
});
document.getElementById("sectionExcelFileInput").addEventListener("change", event => {
  selectedSectionExcelFile = event.target.files[0] || null;
  document.getElementById("sectionExcelResults").style.display = "none";
});
document.getElementById("sectionExcelImportForm").addEventListener("submit", async event => {
  event.preventDefault();
  if (!selectedSectionExcelFile) {
    showToast("Vui lòng chọn file Excel lớp học phần.");
    return;
  }
  const submit = document.getElementById("sectionExcelSubmitBtn");
  submit.disabled = true;
  const body = new FormData();
  body.append("file", selectedSectionExcelFile);
  try {
    const response = await adminApi("/api/admin/academic/sections/import", { method: "POST", body });
    const result = response.data;
    const errors = (result.rows || []).filter(row => !row.success);
    const results = document.getElementById("sectionExcelResults");
    results.innerHTML = `<strong>Đã tạo ${Number(result.successRows || 0)}/${Number(result.totalRows || 0)} lớp; ${Number(result.errorRows || 0)} dòng lỗi.</strong>${errors.length ? `<ul style="margin:8px 0 0;padding-left:20px">${errors.map(row => `<li>Dòng ${Number(row.rowNumber)} (${escapeHtml(row.sectionCode || "chưa có mã")}): ${escapeHtml(row.message)}</li>`).join("")}</ul>` : ""}`;
    results.style.display = "block";
    await loadCoursesAndSections();
    showToast(`Đã nhập ${result.successRows}/${result.totalRows} dòng lớp học phần.`);
  } catch (error) { showApiError(error); }
  finally { submit.disabled = false; }
});

function populateClassEditors() {
  const courseSelect = document.getElementById("mClassCourse");
  const previousCourse = courseSelect.value;
  courseSelect.innerHTML = courses.map(course => `<option value="${course.id}">${escapeHtml(course.courseCode)} · ${escapeHtml(course.courseName)}</option>`).join("");
  if (courses.some(course => String(course.id) === previousCourse)) courseSelect.value = previousCourse;
  const semesterSelect = document.getElementById("mClassSemester");
  const previousSemester = semesterSelect.value;
  semesterSelect.innerHTML = semesters.map(semester => `<option value="${semester.id}">${escapeHtml(semesterLabel(semester))}</option>`).join("");
  if (semesters.some(semester => String(semester.id) === previousSemester)) semesterSelect.value = previousSemester;
  else if (semesters.some(semester => String(semester.id) === selectedSemesterId())) semesterSelect.value = selectedSemesterId();
  else if (semesters.length) semesterSelect.value = semesters[0].id;
  const roomSelect = document.getElementById("mClassRoom");
  const previousRoom = roomSelect.value;
  roomSelect.innerHTML = `<option value="">Chưa xếp phòng</option>${rooms.map(room => `<option value="${room.id}">${escapeHtml(room.roomCode)}${room.roomName ? ` · ${escapeHtml(room.roomName)}` : ""}</option>`).join("")}`;
  if (rooms.some(room => String(room.id) === previousRoom)) roomSelect.value = previousRoom;
}

document.getElementById("openManualCourseBtn").addEventListener("click", () => openManualCourseModal(null));
function openManualCourseModal(editId = null) {
  const isCatalog = activeCourseSubTab === "catalog";
  editingCourseItemType = isCatalog ? "course" : "section";
  editingCourseItemId = editId;
  document.getElementById("catalogFields").style.display = isCatalog ? "block" : "none";
  document.getElementById("classFields").style.display = isCatalog ? "none" : "block";
  const form = document.getElementById("manualCourseForm");
  form.reset();
  if (isCatalog) {
    const course = editId ? courses.find(item => Number(item.id) === Number(editId)) : null;
    document.getElementById("manualModalTitle").textContent = course ? `Cập nhật học phần ${course.courseCode}` : "Thêm học phần mới";
    document.getElementById("mCourseCode").value = course?.courseCode || "";
    document.getElementById("mCourseCredits").value = course?.credits ?? 3;
    document.getElementById("mCourseName").value = course?.courseName || "";
    document.getElementById("mCourseDescription").value = course?.description || "";
    document.getElementById("mCourseActive").value = String(course?.isActive ?? true);
  } else {
    const section = editId ? sections.find(item => Number(item.id) === Number(editId)) : null;
    const meeting = section?.meetings?.[0];
    document.getElementById("manualModalTitle").textContent = section ? `Cập nhật lớp ${section.sectionCode}` : "Mở lớp học phần mới";
    document.getElementById("mClassCode").value = section?.sectionCode || "";
    document.getElementById("mClassCourse").value = String(section?.courseId || courses[0]?.id || "");
    document.getElementById("mClassSemester").value = String(section?.semesterId || selectedSemesterId() || semesters[0]?.id || "");
    document.getElementById("mClassWeekday").value = meeting?.weekday ?? "2";
    document.getElementById("mClassRoom").value = meeting?.id && meeting.roomCode ? String(rooms.find(room => room.roomCode === meeting.roomCode)?.id || "") : "";
    document.getElementById("mClassStartPeriod").value = meeting?.startPeriod ?? 1;
    document.getElementById("mClassEndPeriod").value = meeting?.endPeriod ?? 3;
    document.getElementById("mClassLecturer").value = section?.instructorName || "";
    document.getElementById("mClassStatus").value = section?.sectionStatus || "OPEN";
    document.getElementById("mClassEnrollment").value = section?.currentEnrollment ?? 0;
    document.getElementById("mClassCapacity").value = section?.maxCapacity ?? 45;
  }
  openModal("manualCourseModal");
}

document.getElementById("manualCourseForm").addEventListener("submit", async event => {
  event.preventDefault();
  const submit = document.getElementById("manualSubmitBtn");
  submit.disabled = true;
  try {
    if (editingCourseItemType === "course") {
      const payload = {
        courseCode: document.getElementById("mCourseCode").value.trim().toUpperCase(),
        courseName: document.getElementById("mCourseName").value.trim(),
        credits: Number(document.getElementById("mCourseCredits").value),
        description: document.getElementById("mCourseDescription").value.trim() || null,
        isActive: document.getElementById("mCourseActive").value === "true"
      };
      const path = editingCourseItemId ? `/api/admin/academic/courses/${editingCourseItemId}` : "/api/admin/academic/courses";
      await adminApi(path, { method: editingCourseItemId ? "PUT" : "POST", body: JSON.stringify(payload) });
      showToast(editingCourseItemId ? "Đã cập nhật học phần." : "Đã thêm học phần.");
    } else {
      const semesterId = document.getElementById("mClassSemester").value;
      if (!semesterId) throw new Error("Cần có học kỳ trước khi mở lớp học phần.");
      const payload = {
        semesterId: Number(semesterId),
        courseId: Number(document.getElementById("mClassCourse").value),
        sectionCode: document.getElementById("mClassCode").value.trim().toUpperCase(),
        instructorName: document.getElementById("mClassLecturer").value.trim() || null,
        maxCapacity: Number(document.getElementById("mClassCapacity").value),
        sectionStatus: document.getElementById("mClassStatus").value,
        weekday: Number(document.getElementById("mClassWeekday").value),
        startPeriod: Number(document.getElementById("mClassStartPeriod").value),
        endPeriod: Number(document.getElementById("mClassEndPeriod").value),
        roomId: document.getElementById("mClassRoom").value ? Number(document.getElementById("mClassRoom").value) : null
      };
      const path = editingCourseItemId ? `/api/admin/academic/sections/${editingCourseItemId}` : "/api/admin/academic/sections";
      const response = await adminApi(path, { method: editingCourseItemId ? "PUT" : "POST", body: JSON.stringify(payload) });
      if (response.data?.semesterId) {
        document.getElementById("courseSemesterFilter").value = String(response.data.semesterId);
        const semester = semesters.find(item => String(item.id) === String(response.data.semesterId));
        document.getElementById("quickSemesterLabel").textContent = semester ? semesterLabel(semester) : "Chưa có học kỳ";
        document.getElementById("sidebarSemTitle").textContent = semester ? semesterLabel(semester) : "Chưa có học kỳ";
      }
      showToast(editingCourseItemId ? "Đã cập nhật lớp học phần." : "Đã mở lớp học phần.");
    }
    closeModal("manualCourseModal");
    await loadCoursesAndSections();
  } catch (error) {
    showApiError(error);
  } finally {
    submit.disabled = false;
  }
});

async function deleteCourse(id) {
  const course = courses.find(item => Number(item.id) === Number(id));
  if (!course || !window.confirm(`Xóa học phần ${course.courseCode} · ${course.courseName}?`)) return;
  try {
    await adminApi(`/api/admin/academic/courses/${id}`, { method: "DELETE" });
    showToast("Đã xóa học phần.");
    await loadCoursesAndSections();
  } catch (error) { showApiError(error); }
}

async function deleteSection(id) {
  const section = sections.find(item => Number(item.id) === Number(id));
  if (!section || !window.confirm(`Xóa lớp học phần ${section.sectionCode}?`)) return;
  try {
    await adminApi(`/api/admin/academic/sections/${id}`, { method: "DELETE" });
    showToast("Đã xóa lớp học phần.");
    await loadCoursesAndSections();
  } catch (error) { showApiError(error); }
}

const excelDropzone = document.getElementById("excelDropzone");
const excelFileInput = document.getElementById("excelFileInput");
const excelPickedInfo = document.getElementById("excelPickedInfo");
document.getElementById("openExcelModalBtn").addEventListener("click", () => {
  selectedExcelFile = null;
  excelFileInput.value = "";
  excelPickedInfo.classList.remove("show");
  openModal("excelModal");
});
excelDropzone.addEventListener("click", () => excelFileInput.click());
excelDropzone.addEventListener("dragover", event => { event.preventDefault(); excelDropzone.classList.add("drag"); });
excelDropzone.addEventListener("dragleave", () => excelDropzone.classList.remove("drag"));
excelDropzone.addEventListener("drop", event => {
  event.preventDefault(); excelDropzone.classList.remove("drag");
  if (event.dataTransfer.files[0]) handleExcelSelect(event.dataTransfer.files[0]);
});
excelFileInput.addEventListener("change", event => { if (event.target.files[0]) handleExcelSelect(event.target.files[0]); });
function handleExcelSelect(file) {
  selectedExcelFile = file;
  document.getElementById("excelFileName").textContent = `${file.name} (${Math.max(1, Math.round(file.size / 1024))} KB)`;
  excelPickedInfo.classList.add("show");
}
document.getElementById("clearExcelFile").addEventListener("click", () => {
  selectedExcelFile = null; excelFileInput.value = ""; excelPickedInfo.classList.remove("show");
});
document.getElementById("excelImportForm").addEventListener("submit", async event => {
  event.preventDefault();
  if (!selectedExcelFile) { showToast("Vui lòng chọn tệp Excel."); return; }
  const body = new FormData();
  body.append("file", selectedExcelFile);
  try {
    const response = await adminApi("/api/admin/academic/courses/import", { method: "POST", body });
    const result = response.data;
    closeModal("excelModal");
    const report = document.getElementById("courseImportReport");
    const message = "Đã nhập " + result.successRows + "/" + result.totalRows + " dòng. Đã bỏ qua " + result.errorRows + " dòng.";
    report.hidden = !result.errorRows;
    report.open = !!result.errorRows;
    report.querySelector("summary").textContent = message;
    report.querySelector("ul").replaceChildren(...result.rows.filter(row => !row.success).map(row => {
      const item = document.createElement("li");
      item.textContent = "Dòng " + row.rowNumber + " — " + row.message;
      return item;
    }));
    showToast(message);
    await loadCoursesAndSections();
  } catch (error) { showApiError(error); }
});

async function loadPrerequisites() {
  const [courseResponse, relationResponse] = await Promise.all([
    adminApi("/api/admin/academic/courses"),
    adminApi("/api/admin/prerequisites")
  ]);
  courses = courseResponse.data || [];
  prerequisiteRelations = relationResponse.data || [];
  if (!prerequisiteRelations.some(relation => relation.id === selectedPrerequisiteId)) {
    selectedPrerequisiteId = prerequisiteRelations[0]?.id ?? null;
  }
  populatePrerequisiteOptions();
  renderPrerequisiteList();
  renderSelectedPrerequisite();
}

function populatePrerequisiteOptions() {
  const options = courses.map(course => `<option value="${course.id}">${escapeHtml(course.courseCode)} · ${escapeHtml(course.courseName)}</option>`).join("");
  document.getElementById("pTargetCourse").innerHTML = options;
  document.getElementById("pPrerequisiteCourse").innerHTML = options;
}

function renderPrerequisiteList() {
  const query = document.getElementById("prereqSearchInput").value.trim().toLowerCase();
  const relations = prerequisiteRelations.filter(item => !query
    || `${item.courseCode} ${item.courseName} ${item.prerequisiteCourseCode} ${item.prerequisiteCourseName}`.toLowerCase().includes(query));
  document.getElementById("prereqTotalText").textContent = `${prerequisiteRelations.length} quan hệ`;
  const list = document.getElementById("prereqList");
  if (!relations.length) {
    list.innerHTML = `<div style="padding:28px;text-align:center;color:#8992a8;font-size:13px">${prerequisiteRelations.length ? "Không tìm thấy điều kiện phù hợp." : "Chưa có điều kiện tiên quyết trong cơ sở dữ liệu."}</div>`;
    return;
  }
  list.innerHTML = relations.map(item => `<button class="prereq-item ${item.id === selectedPrerequisiteId ? "active" : ""}" type="button" onclick="selectPrerequisite(${Number(item.id)})"><span class="course-pill">${escapeHtml(item.courseCode)}</span><div class="prereq-item-info"><strong>${escapeHtml(item.courseName)}</strong><small>Tiên quyết: ${escapeHtml(item.prerequisiteCourseCode)} · ${escapeHtml(item.prerequisiteCourseName)}</small></div><svg class="prereq-chev" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 18 6-6-6-6"/></svg></button>`).join("");
}

function renderSelectedPrerequisite() {
  const relation = prerequisiteRelations.find(item => item.id === selectedPrerequisiteId);
  if (!relation) {
    document.getElementById("treePanelTitle").textContent = "Cây điều kiện · Chưa chọn học phần";
    document.getElementById("treeCanvas").innerHTML = `<div style="padding:40px;color:#8992a8">Chọn hoặc thêm quan hệ tiên quyết để xem.</div>`;
    document.getElementById("deleteTreeBtn").disabled = true;
    document.getElementById("editTreeBtn").style.display = "none";
    return;
  }
  document.getElementById("deleteTreeBtn").disabled = false;
  document.getElementById("editTreeBtn").style.display = "inline-flex";
  document.getElementById("treePanelTitle").textContent = `Điều kiện · ${relation.courseName}`;
  const branches = prerequisiteRelations.filter(item => item.courseId === relation.courseId);
  const canvas = document.getElementById("treeCanvas");
  canvas.innerHTML = `<div class="tree-node target"><div class="node-code">${escapeHtml(relation.courseCode)}</div>
    <div class="node-name">${escapeHtml(relation.courseName)}</div></div>
    <div class="tree-vline"></div><strong>${branches.length} học phần tiên quyết trực tiếp</strong>
    <p style="margin:10px;text-align:center">Chọn một quan hệ để sửa hoặc xóa</p>
    <div style="display:flex;gap:10px;justify-content:center;flex-wrap:wrap">
    ${branches.map(item => `<button type="button" class="tree-node" aria-pressed="${item.id === relation.id}"
      onclick="selectPrerequisite(${Number(item.id)})" style="cursor:pointer;${item.id === relation.id ? "outline:2px solid #5145bf;background:#efedff" : ""}">
      <span class="node-code">${escapeHtml(item.prerequisiteCourseCode)}</span><br>
      ${escapeHtml(item.prerequisiteCourseName)}${item.id === relation.id ? "<br><strong>Đang chọn</strong>" : ""}</button>`).join("")}
    </div>`;
}

function selectPrerequisite(id) {
  selectedPrerequisiteId = id;
  renderPrerequisiteList();
  renderSelectedPrerequisite();
}
document.getElementById("prereqSearchInput").addEventListener("input", renderPrerequisiteList);
document.getElementById("openAddPrereqBtn").addEventListener("click", () => {
  editingPrerequisiteId = null;
  document.getElementById("prereqModalTitle").textContent = "Thêm điều kiện tiên quyết";
  document.getElementById("prereqSubmitBtn").textContent = "Tạo điều kiện";
  document.getElementById("prereqForm").reset();
  openModal("prereqModal");
});
document.getElementById("editTreeBtn").addEventListener("click", () => {
  const relation = prerequisiteRelations.find(item => item.id === selectedPrerequisiteId);
  if (!relation) return;
  editingPrerequisiteId = relation.id;
  document.getElementById("prereqForm").reset();
  document.getElementById("pTargetCourse").value = String(relation.courseId);
  document.getElementById("pPrerequisiteCourse").value = String(relation.prerequisiteCourseId);
  document.getElementById("prereqModalTitle").textContent = "Chỉnh sửa điều kiện tiên quyết";
  document.getElementById("prereqSubmitBtn").textContent = "Lưu thay đổi";
  openModal("prereqModal");
});
document.getElementById("deleteTreeBtn").addEventListener("click", async () => {
  const relation = prerequisiteRelations.find(item => item.id === selectedPrerequisiteId);
  if (!relation || !confirm(`Xóa yêu cầu hoàn thành ${relation.prerequisiteCourseCode} trước khi học ${relation.courseCode}?`)) return;
  try {
    await adminApi(`/api/admin/prerequisites/courses/${relation.courseId}/${relation.prerequisiteCourseId}`, { method: "DELETE" });
    prerequisiteRelations = prerequisiteRelations.filter(item => item.id !== relation.id);
    selectedPrerequisiteId = prerequisiteRelations[0]?.id ?? null;
    renderPrerequisiteList(); renderSelectedPrerequisite();
    showToast("Đã xóa điều kiện tiên quyết.");
  } catch (error) { showApiError(error); }
});
document.getElementById("prereqForm").addEventListener("submit", async event => {
  event.preventDefault();
  const courseId = Number(document.getElementById("pTargetCourse").value);
  const prerequisiteCourseId = Number(document.getElementById("pPrerequisiteCourse").value);
  if (!courseId || !prerequisiteCourseId || courseId === prerequisiteCourseId) {
    showToast("Hãy chọn hai học phần khác nhau.");
    return;
  }
  try {
    const path = editingPrerequisiteId
      ? `/api/admin/prerequisites/${editingPrerequisiteId}`
      : "/api/admin/prerequisites";
    const response = await adminApi(path, {
      method: editingPrerequisiteId ? "PUT" : "POST",
      body: JSON.stringify({ courseId, prerequisiteCourseId })
    });
    if (editingPrerequisiteId) {
      prerequisiteRelations = prerequisiteRelations.map(item => item.id === editingPrerequisiteId ? response.data : item);
    } else {
      prerequisiteRelations.unshift(response.data);
    }
    selectedPrerequisiteId = response.data.id;
    editingPrerequisiteId = null;
    closeModal("prereqModal");
    renderPrerequisiteList(); renderSelectedPrerequisite();
    showToast("Đã lưu điều kiện tiên quyết vào cơ sở dữ liệu.");
  } catch (error) { showApiError(error); }
});

function prettyDetail(value) {
  if (!value) return "—";
  try { return JSON.stringify(JSON.parse(value)); } catch (_) { return value; }
}

async function loadLogs() {
  if (activeLogTab === "activities") {
    const query = new URLSearchParams();
    const from = document.getElementById("logFromDate").value;
    const to = document.getElementById("logToDate").value;
    if (from) query.set("from", from);
    if (to) query.set("to", to);
    const response = await adminApi(`/api/admin/system-logs/activities${query.size ? `?${query}` : ""}`);
    activityLogs = response.data || [];
    renderLogsTable();
    return;
  }
  const response = await adminApi("/api/admin/system-logs/ai");
  aiLogs = response.data || [];
  renderLogsTable();
}

function renderLogsTable() {
  const head = document.getElementById("logsThead");
  const body = document.getElementById("logsTbody");
  if (activeLogTab === "activities") {
    head.innerHTML = `<tr><th>NGƯỜI THỰC HIỆN</th><th>THAO TÁC</th><th>ĐỐI TƯỢNG</th><th>CHI TIẾT</th><th>ĐỊA CHỈ IP</th><th>THỜI ĐIỂM</th></tr>`;
    const logs = activityLogs;
    document.getElementById("logKpiTotal").textContent = logs.length.toLocaleString("vi-VN");
    document.getElementById("logKpiToday").textContent = logs.filter(log => log.createdAt && new Date(log.createdAt).toDateString() === new Date().toDateString()).length.toLocaleString("vi-VN");
    document.getElementById("logKpiUsers").textContent = new Set(logs.map(log => log.actorName).filter(Boolean)).size.toLocaleString("vi-VN");
    document.getElementById("logKpiActions").textContent = new Set(logs.map(log => log.actionCode).filter(Boolean)).size.toLocaleString("vi-VN");
    document.getElementById("quickActivityCount").textContent = `${logs.length.toLocaleString("vi-VN")} bản ghi trong bộ lọc`;
    renderRecentActivity(logs);
    renderActivityChart(activityLogs);
    if (!logs.length) { setTableMessage("logsTbody", 6, "Không có nhật ký hoạt động trong khoảng thời gian đã chọn."); return; }
    body.innerHTML = logs.map(log => `<tr><td>${escapeHtml(log.actorName || "Hệ thống")}</td><td class="code-bold">${escapeHtml(log.actionCode || "—")}</td><td>${escapeHtml(log.entityType || "—")}${log.entityId ? ` #${escapeHtml(log.entityId)}` : ""}</td><td title="${escapeHtml(prettyDetail(log.detail))}">${escapeHtml(prettyDetail(log.detail))}</td><td>${escapeHtml(log.ipAddress || "—")}</td><td>${formatDateTime(log.createdAt)}</td></tr>`).join("");
  } else {
    head.innerHTML = `<tr><th>MÃ YÊU CẦU</th><th>TÁC VỤ</th><th>NHÀ CUNG CẤP / MÔ HÌNH</th><th>THỜI GIAN PHẢN HỒI</th><th>TRẠNG THÁI</th><th>THỜI ĐIỂM</th></tr>`;
    const from = document.getElementById("logFromDate").value;
    const to = document.getElementById("logToDate").value;
    const logs = aiLogs.filter(log => {
      const day = log.calledAt ? String(log.calledAt).slice(0, 10) : "";
      return (!from || day >= from) && (!to || day <= to);
    });
    const successCount = logs.filter(log => String(log.callStatus).toUpperCase() === "SUCCESS").length;
    document.getElementById("logKpiTotal").textContent = logs.length.toLocaleString("vi-VN");
    document.getElementById("logKpiToday").textContent = successCount.toLocaleString("vi-VN");
    document.getElementById("logKpiUsers").textContent = new Set(logs.map(log => log.provider).filter(Boolean)).size.toLocaleString("vi-VN");
    document.getElementById("logKpiActions").textContent = new Set(logs.map(log => log.operationType).filter(Boolean)).size.toLocaleString("vi-VN");
    if (!logs.length) { setTableMessage("logsTbody", 6, "Không có nhật ký AI trong khoảng thời gian đã chọn."); return; }
    body.innerHTML = logs.map(log => {
      const success = String(log.callStatus).toUpperCase() === "SUCCESS";
      return `<tr><td class="code-bold">AI-${escapeHtml(log.id)}</td><td>${escapeHtml(log.operationType || "—")}</td><td>${escapeHtml([log.provider, log.modelName].filter(Boolean).join(" · ") || "—")}</td><td>${log.responseTimeMs == null ? "—" : `${Number(log.responseTimeMs).toLocaleString("vi-VN")} ms`} · ${Number(log.totalTokens || 0).toLocaleString("vi-VN")} tokens</td><td><span class="status-pill ${success ? "st-active" : "st-locked"}">${escapeHtml(log.callStatus || "—")}</span></td><td>${formatDateTime(log.calledAt)}</td></tr>`;
    }).join("");
  }
}

function renderRecentActivity(logs) {
  const container = document.getElementById("overviewRecentActivity");
  if (!logs?.length) {
    container.innerHTML = `<div class="activity-item"><div class="act-text">Chưa có hoạt động quản trị được ghi nhận.</div></div>`;
    return;
  }
  container.innerHTML = logs.slice(0, 4).map(log => `<div class="activity-item"><div class="act-ic"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="3" width="16" height="18" rx="2"/><path d="M8 8h8M8 12h8M8 16h5"/></svg></div><div class="act-text">${escapeHtml(log.actionCode)} · ${escapeHtml(log.actorName || "Hệ thống")}</div><div class="act-time">${formatDateTime(log.createdAt)}</div></div>`).join("");
}

function renderActivityChart(logs) {
  const chart = document.getElementById("activityChart");
  if (!chart) return;
  const range = document.getElementById("chartRange")?.value || "7d";
  const dayCount = range === "30d" ? 30 : 7;
  const bucketCount = dayCount === 30 ? 5 : 7;
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  const buckets = Array.from({ length: bucketCount }, (_, offset) => {
    const date = new Date(today);
    date.setDate(today.getDate() - (dayCount === 30 ? (bucketCount - offset - 1) * 7 : bucketCount - offset - 1));
    return { date, count: 0 };
  });
  logs.forEach(log => {
    if (!log.createdAt) return;
    const date = new Date(log.createdAt);
    date.setHours(0, 0, 0, 0);
    const daysAgo = Math.floor((today.getTime() - date.getTime()) / 86400000);
    if (daysAgo < 0 || daysAgo >= dayCount) return;
    const bucketIndex = dayCount === 30 ? bucketCount - 1 - Math.floor(daysAgo / 7) : bucketCount - 1 - daysAgo;
    buckets[bucketIndex].count++;
  });
  const maximum = Math.max(1, ...buckets.map(item => item.count));
  document.getElementById("chartSubLabel").textContent = `Hoạt động quản trị trong ${dayCount} ngày`;
  chart.innerHTML = buckets.map(item => {
    const height = item.count ? Math.max(5, Math.round(item.count / maximum * 100)) : 0;
    const day = dayCount === 7
      ? item.date.toLocaleDateString("vi-VN", { weekday: "short" }).replace("Th ", "T")
      : `Tuần ${buckets.indexOf(item) + 1}`;
    return `<div class="bar-col"><div class="bar-track"><div class="bar-fill" style="height:${height}%"><span class="bar-tip">${item.count.toLocaleString("vi-VN")} hoạt động</span></div></div><span class="bar-day">${escapeHtml(day)}</span></div>`;
  }).join("");
}

document.getElementById("chartRange").addEventListener("change", () => renderActivityChart(activityLogs));

async function loadOverviewHealth() {
  try {
    const response = await adminApi("/api/health");
    const online = response.data === "UP";
    document.getElementById("backendHealthDot").className = `status-dot ${online ? "dot-ok" : "dot-warn"}`;
    document.getElementById("backendHealthText").textContent = online ? "Đang hoạt động" : "Không phản hồi";
    document.getElementById("backendHealthValue").textContent = online ? "UP" : "DOWN";
    document.getElementById("overviewHealthUpdated").textContent = `Cập nhật ${new Date().toLocaleTimeString("vi-VN")}`;
  } catch (_) {
    document.getElementById("backendHealthDot").className = "status-dot dot-warn";
    document.getElementById("backendHealthText").textContent = "Không kết nối được";
    document.getElementById("backendHealthValue").textContent = "DOWN";
  }
  try {
    const response = await adminApi("/api/admin/system-logs/ai");
    document.getElementById("aiLogCount").textContent = (response.data || []).length.toLocaleString("vi-VN");
  } catch (_) {
    document.getElementById("aiLogCount").textContent = "—";
  }
}

document.querySelectorAll("#logSubTabs .sub-tab-btn").forEach(button => button.addEventListener("click", () => {
  activeLogTab = button.dataset.logtab;
  document.querySelectorAll("#logSubTabs .sub-tab-btn").forEach(tab => tab.classList.toggle("active", tab === button));
  document.getElementById("exportLogsExcelBtn").style.display = activeLogTab === "activities" ? "inline-flex" : "none";
  loadLogs().catch(showApiError);
}));
document.getElementById("applyLogFilterBtn").addEventListener("click", () => loadLogs().then(() => showToast("Đã lọc nhật ký từ cơ sở dữ liệu.")).catch(showApiError));
document.getElementById("exportLogsExcelBtn").addEventListener("click", async () => {
  try {
    const headers = new Headers({ Authorization: `Bearer ${accessToken}` });
    const response = await fetch(`${API_BASE_URL}/api/admin/system-logs/activities/export`, { headers });
    if (!response.ok) throw new Error("Không thể xuất nhật ký hoạt động.");
    const blob = await response.blob();
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = "activity-logs.xlsx";
    link.click();
    URL.revokeObjectURL(link.href);
    showToast("Đã tải nhật ký hoạt động từ máy chủ.");
  } catch (error) { showApiError(error); }
});

document.getElementById("saveSystemSettingsBtn")?.addEventListener("click", () => showToast("Thiết lập giao diện được lưu trong phiên hiện tại."));
document.getElementById("supportTicketForm")?.addEventListener("submit", event => {
  event.preventDefault();
  showToast("Chức năng gửi yêu cầu hỗ trợ chưa được cung cấp bởi Backend.");
});

document.querySelectorAll("#nav button").forEach(button => button.addEventListener("click", () => switchPage(button.dataset.page, true)));
document.getElementById("helpSettingsNavBtn")?.addEventListener("click", () => switchPage("settings", true));
window.addEventListener("popstate", event => switchPage(event.state?.page || location.hash.slice(1) || "overview", false));
window.addEventListener("hashchange", () => switchPage(location.hash.slice(1) || "overview", false));

const userMenu = document.getElementById("userMenu");
document.getElementById("userTrigger").addEventListener("click", event => { event.stopPropagation(); userMenu.classList.toggle("open"); });
document.addEventListener("click", () => userMenu.classList.remove("open"));
function adminLogout() {
  adminApi("/api/auth/logout", { method: "POST" }).catch(() => {}).finally(() => {
    authStore.removeItem("smartedu_access_token");
    authStore.removeItem("smartedu_user");
    window.location.replace("super_index.html");
  });
}

document.addEventListener("keydown", event => {
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
    event.preventDefault(); document.getElementById("globalSearchInput").focus();
  }
  if (event.key === "Escape") document.querySelectorAll(".overlay.open").forEach(overlay => overlay.classList.remove("open"));
});

document.getElementById("globalSearchInput").addEventListener("input", event => {
  const query = event.target.value.trim();
  if (!query) return;
  if (document.getElementById("page-accounts").classList.contains("active")) {
    document.getElementById("accSearch").value = query;
    loadAccounts().catch(showApiError);
  } else if (document.getElementById("page-courses").classList.contains("active")) {
    document.getElementById("courseSearchInput").value = query;
    loadCoursesAndSections().catch(showApiError);
  }
});

function adminStart() {
  if (!accessToken || !sessionUser || sessionUser.role !== "ADMIN") {
    window.location.replace(sessionUser?.role === "STUDENT" && accessToken ? "user_edit.html" : "super_index.html");
    return;
  }
  watchSession(API_BASE_URL, accessToken);
  const displayName = sessionUser.fullName || sessionUser.username || sessionUser.email || "Quản trị viên";
  document.querySelector("#userTrigger .user-info strong").textContent = displayName;
  document.querySelector("#userTrigger .user-info small").textContent = "Quản trị viên";
  document.querySelector("#userTrigger .avatar").textContent = getInitials(displayName);
  document.getElementById("accStatusFilter").value = "all";
  const initialPage = document.getElementById(`page-${location.hash.slice(1)}`) ? location.hash.slice(1) : "overview";
  switchPage(initialPage, false);
  history.replaceState({ page: initialPage }, "", `#${initialPage}`);

  Promise.allSettled([loadAccounts(), loadAcademicData(), loadLogs(), loadOverviewHealth()]).then(results => {
    results.filter(result => result.status === "rejected").forEach(result => showApiError(result.reason));
  });
}

adminStart();
