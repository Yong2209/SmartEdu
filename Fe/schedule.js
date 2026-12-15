window.addEventListener("smartedu:student-ready", ({ detail: { request, requestApi } }) => {
  const $ = (id) => document.getElementById(id);
  const MAX_OPTIONS = 20;
  const days = ["Chủ nhật", "Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7"];
  const colors = ["ev-blue", "ev-purple", "ev-green", "ev-teal", "ev-amber", "ev-pink"];
  let semesters = [];
  let semester = null;
  let courses = [];
  let allCatalogCourses = [];
  let catalogSections = [];
  const selection = new Map();
  let expandedCatalogCourseIds = new Set();
  let planId = null;
  let passedRecords = [];
  let academicRecords = [];
  let transcriptImportErrors = [];
  let editingAcademicRecordId = null;
  let prerequisiteCheckRequest = 0;
  let prerequisiteCheck = null;
  let prerequisiteCheckError = "";
  let planSettingsLoaded = false;
  let currentStep = 1;
  let options = [];
  let activeOptionId = null;
  let weeklySchedule = null;
  let scheduleRange = null;
  let activeScheduleSemesterId = null;
  let savedSchedules = [];
  const savedOptionIds = new Set();
  let activeSavedScheduleId = null;
  let selectedForCompare = new Set();
  let weekIndex = 0;
  let editingSection = null;
  let scheduleBusy = false;
  let scheduleSource = "catalog";
  let semesterRequest = 0;
  let manualCourses = readManualCourses();

  let manualDraft = null;
  let manualEditingId = null;
  let manualOptionSequence = 0;
  const manualStorageKey = "smartedu_manual_schedule_courses";
  const periodClock = ["07:00", "07:50", "08:50", "09:40", "10:40", "11:30", "13:00", "13:50", "14:50", "15:40", "16:40", "17:30", "18:20"];

  function esc(value) {
    return String(value == null ? "" : value).replace(/[&<>"']/g, ch => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    }[ch]));
  }

  function toast(message) {
    const el = $("toast");
    if (!el) return;
    $("toastTxt").textContent = message;
    el.classList.add("show");
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => el.classList.remove("show"), 3200);
  }

  async function api(path, options = {}) {
    const payload = await requestApi(path, options);
    return Object.prototype.hasOwnProperty.call(payload, "data") ? payload.data : payload;
  }

  async function downloadExport(format) {
    if (!activeOptionId) return toast("Hãy chọn một phương án thời khóa biểu trước.");
    const option = activeOption();
    if (option?.manual) {
      if (format === "PDF") return printManualSchedule();
      if (format === "PNG") return downloadManualPng();
    }
    const response = await request("/api/schedules/export", {
      method: "POST",
      body: JSON.stringify({ optionId: activeOptionId, format })
    });
    if (!response.ok) {
      const body = await response.json().catch(() => ({}));
      throw new Error(body.message || "Không thể xuất thời khóa biểu.");
    }
    const blob = await response.blob();
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `thoi-khoa-bieu.${format.toLowerCase()}`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  }

  function printManualSchedule() {
    const meetings = weeklySchedule?.meetings || [];
    const popup = window.open("", "_blank", "width=1200,height=850");
    if (!popup) return toast("Cho phép cửa sổ in để lưu lịch nhập tay thành PDF.");
    const rows = meetings.map(meeting => `<tr><td>${esc(weekDayLabel(meeting.weekday))}</td><td>${esc(meeting.startTime)}–${esc(meeting.endTime)}</td><td>${esc(meeting.courseCode)} · ${esc(meeting.courseName)}</td><td>${esc(meeting.sectionCode)} · ${esc(meeting.className)}</td><td>${esc(meeting.instructorName)}</td><td>${esc(meeting.roomName)}${meeting.campusName ? ` · ${esc(meeting.campusName)}` : ""}</td></tr>`).join("");
    popup.document.write(`<!doctype html><html lang="vi"><meta charset="utf-8"><title>${esc(activeOption()?.optionName || "Thời khóa biểu")}</title><style>body{font:14px Arial,sans-serif;color:#20283b;padding:28px}h1{font-size:22px}p{color:#56617a}table{width:100%;border-collapse:collapse}th,td{padding:9px;border:1px solid #d9deea;text-align:left;vertical-align:top}th{background:#f2f1ff}@media print{body{padding:0}}</style><h1>${esc(activeOption()?.optionName || "Thời khóa biểu nhập tay")}</h1><p>${esc(activeOption()?.totalCredits)} tín chỉ · ${esc(activeOption()?.totalScore)} điểm · Lịch lặp hàng tuần</p><table><thead><tr><th>Ngày</th><th>Giờ học</th><th>Học phần</th><th>Lớp</th><th>Giảng viên</th><th>Phòng</th></tr></thead><tbody>${rows}</tbody></table></html>`);
    popup.document.close();
    popup.focus();
    setTimeout(() => popup.print(), 250);
  }

  async function downloadManualPng() {
    const meetings = weeklySchedule?.meetings || [];
    if (!meetings.length) return toast("Chưa có dữ liệu để xuất ảnh.");
    const canvas = document.createElement("canvas");
    canvas.width = 1800; canvas.height = 1320;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#ffffff"; ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = "#182137"; ctx.font = "bold 32px Arial"; ctx.fillText(activeOption()?.optionName || "Thời khóa biểu", 48, 55);
    ctx.font = "18px Arial"; ctx.fillStyle = "#68738b"; ctx.fillText(`${activeOption()?.totalCredits} tín chỉ · ${activeOption()?.totalScore} điểm · Lịch lặp hàng tuần`, 48, 88);
    const x0 = 130, y0 = 135, cellW = 235, cellH = 93;
    ctx.textAlign = "center"; ctx.font = "bold 17px Arial"; ctx.fillStyle = "#4b5570";
    days.forEach((day, index) => ctx.fillText(day, x0 + index * cellW + cellW / 2, y0 - 14));
    for (let period = 1; period <= 12; period++) {
      const y = y0 + (period - 1) * cellH;
      ctx.fillStyle = "#fcfcff"; ctx.fillRect(0, y, x0, cellH);
      ctx.fillStyle = "#273047"; ctx.font = "bold 14px Arial"; ctx.textAlign = "center";
      ctx.fillText(`Tiết ${period}`, 64, y + 45);
      ctx.strokeStyle = "#dfe2ec"; ctx.strokeRect(0, y, x0, cellH);
      for (let day = 1; day <= 7; day++) {
        const x = x0 + (day - 1) * cellW;
        ctx.strokeStyle = "#dfe2ec"; ctx.strokeRect(x, y, cellW, cellH);
        const meeting = meetings.find(item => Number(item.weekday) === day && Number(item.startPeriod) === period);
        if (!meeting) continue;
        const span = Math.max(1, Number(meeting.endPeriod) - Number(meeting.startPeriod) + 1);
        const cardHeight = cellH * span - 8;
        const palette = ["#dbeafe", "#e9e5ff", "#dcfce7", "#ccfbf1", "#fef3c7", "#fce7f3"];
        const hash = String(meeting.courseId).split("").reduce((sum, char) => sum + char.charCodeAt(0), 0);
        ctx.fillStyle = palette[hash % palette.length]; ctx.fillRect(x + 4, y + 4, cellW - 8, cardHeight);
        ctx.fillStyle = "#20283b"; ctx.textAlign = "left"; ctx.font = "bold 11px Arial";
        ctx.fillText(`${meeting.courseCode} · ${meeting.sectionCode} · ${meeting.className || ""}`, x + 10, y + 21, cellW - 20);
        ctx.font = "11px Arial"; ctx.fillText(String(meeting.courseName), x + 10, y + 37, cellW - 20);
        ctx.fillText(`${meeting.startTime}–${meeting.endTime}`, x + 10, y + 53, cellW - 20);
        ctx.fillText(`${meeting.roomName}${meeting.campusName ? ` · ${meeting.campusName}` : ""}`, x + 10, y + 69, cellW - 20);
        ctx.fillText(String(meeting.instructorName), x + 10, y + 85, cellW - 20);
      }
    }
    const blob = await new Promise(resolve => canvas.toBlob(resolve, "image/png"));
    if (!blob) return toast("Không thể tạo ảnh trên trình duyệt này.");
    const url = URL.createObjectURL(blob), link = document.createElement("a");
    link.href = url; link.download = "thoi-khoa-bieu-nhap-tay.png"; link.click();
    URL.revokeObjectURL(url);
  }

  function setStatus(title, detail, error = false) {
    $("scheduleStatusTitle").textContent = title;
    $("scheduleStatusText").textContent = detail;
    $("validStat").textContent = "";
    $("scheduleStatusTitle").closest(".valid-banner").classList.toggle("status-error", error);
  }

  function setBusy(button, busy, busyText = "Đang xử lý...") {
    if (!button) return;
    if (busy) {
      button.dataset.originalHtml = button.innerHTML;
      button.disabled = true;
      button.textContent = busyText;
    } else {
      button.disabled = false;
      if (button.dataset.originalHtml) button.innerHTML = button.dataset.originalHtml;
    }
  }

  function readManualCourses() {
    try {
      const saved = JSON.parse(localStorage.getItem("smartedu_manual_schedule_courses") || "[]");
      return Array.isArray(saved) ? saved : [];
    } catch (_) { return []; }
  }

  function persistManualCourses() {
    localStorage.setItem(manualStorageKey, JSON.stringify(manualCourses));
  }

  function newLocalId(prefix) {
    return `${prefix}-${window.crypto?.randomUUID ? window.crypto.randomUUID() : `${Date.now()}-${Math.random().toString(16).slice(2)}`}`;
  }

  function weekDayLabel(value) {
    return days[Number(value) - 1] || `Thứ ${value}`;
  }

  function periodToTime(period, end = false) {
    const n = Number(period);
    return periodClock[Math.max(0, Math.min(12, n - (end ? 0 : 1)))] || "";
  }

  function formatMeetingTime(meeting) {
    const start = meeting.startTime ? String(meeting.startTime).slice(0, 5) : periodToTime(meeting.startPeriod);
    const end = meeting.endTime ? String(meeting.endTime).slice(0, 5) : periodToTime(meeting.endPeriod, true);
    return `${start}–${end} · tiết ${meeting.startPeriod}–${meeting.endPeriod}`;
  }

  // Both tabs operate on the same course -> section codes. Source lists are inventories.
  const normalizedCode = value => String(value ?? "").trim().normalize("NFC").toUpperCase();
  const courseKey = course => normalizedCode(course.courseCode);
  const sectionKey = section => normalizedCode(section.sectionCode);
  const isSelected = (course, section) => selection.get(courseKey(course))?.has(sectionKey(section)) ?? false;

  function catalogCourse(code) {
    return courses.find(c => courseKey(c) === code) || allCatalogCourses.find(c => courseKey(c) === code);
  }

  function availableFor(course) {
    if (!course) return [];
    return catalogSections.filter(s => Number(s.courseId) === Number(course.id)
      && s.sectionStatus === "OPEN" && Number(s.currentEnrollment) < Number(s.maxCapacity));
  }

  function selectSections(course, sections, add) {
    const code = courseKey(course);
    const picked = selection.get(code) || new Set();
    for (const section of sections) {
      if (add) picked.add(sectionKey(section));
      else picked.delete(sectionKey(section));
    }
    if (picked.size) selection.set(code, picked);
    else selection.delete(code);
  }

  function selectedCourses() {
    return [...selection].map(([code, codes]) => {
      const catalog = catalogCourse(code);
      const local = manualCourses.find(c => courseKey(c) === code);
      const sections = new Map((local?.sections || []).map(s => [sectionKey(s), s]));
      // Use the official timetable and credits when the same class exists in both inventories.
      for (const section of availableFor(catalog)) sections.set(sectionKey(section), section);
      return { ...(catalog || local), courseCode: code, localId: catalog?.id ?? local?.localId,
        sections: [...codes].map(k => sections.get(k)).filter(Boolean) };
    });
  }

  function catalogIds() {
    return selectedCourses().filter(c => c.id != null).map(c => c.id);
  }

  function needsLocalSchedule() {
    return selectedCourses().some(c => c.sections.some(s => s.id == null));
  }

  function selectionChanged() {
    options = [];
    activeOptionId = null;
    selectedForCompare.clear();
    weeklySchedule = null;
    prerequisiteCheck = null;
    prerequisiteCheckError = "";
    renderStep1();
    refreshPrerequisiteCheck();
  }

  function sectionControl(course, section) {
    const checked = isSelected(course, section);
    return `<label class="section-choice"><input type="checkbox" data-pick-course="${esc(courseKey(course))}"
      data-pick-section="${esc(sectionKey(section))}" aria-label="Chọn lớp ${esc(section.sectionCode)} của ${esc(course.courseCode)}"
      ${checked ? "checked" : ""}> ${checked ? "Đã chọn" : "Chọn lớp"}</label>`;
  }

  function courseControl(course, sections) {
    const count = sections.filter(s => isSelected(course, s)).length;
    return `<input type="checkbox" class="c-chk" data-pick-course="${esc(courseKey(course))}"
      ${count && count === sections.length ? "checked" : ""} ${count && count < sections.length ? "data-partial" : ""}
      ${sections.length ? "" : "disabled"} aria-label="Chọn ${esc(course.courseCode)}">`;
  }

  function changeSelection(event) {
    const input = event.target.closest("input[data-pick-course]");
    if (!input) return;
    const {pickCourse: code, pickSection: sectionCode} = input.dataset;
    const catalog = event.currentTarget.id === "schCourseList";
    const course = catalog ? catalogCourse(code) : manualCourses.find(c => courseKey(c) === code);
    const sections = catalog ? availableFor(course) : course.sections;
    selectSections(course, sections.filter(s => !sectionCode || sectionKey(s) === sectionCode), input.checked);
    selectionChanged();
    const controls = event.currentTarget.querySelectorAll("input[data-pick-course]");
    [...controls].find(el => el.dataset.pickCourse === code && el.dataset.pickSection === sectionCode)
      ?.focus({preventScroll:true});
  }

  function renderSelected(chosen) {
    $("schSelList").innerHTML = chosen.map(course => {
      const code = esc(course.courseCode);
      return `<div class="sel-group">
        <div class="sel-item"><strong>${code} · ${esc(course.courseName)} (${course.credits} TC)</strong>
          <button type="button" data-remove-course="${code}" aria-label="Bỏ học phần ${code}">×</button></div>
        ${course.sections.map(section => `<div class="sel-item sel-class"><span>${esc(section.sectionCode)}
          <small>${section.id == null ? "Nhập tay" : "Danh mục"}</small></span>
          <button type="button" data-remove-course="${code}" data-remove-section="${esc(sectionKey(section))}"
            aria-label="Bỏ lớp ${esc(section.sectionCode)} của ${code}">×</button></div>`).join("")}</div>`;
    }).join("") || '<div class="empty-state">Chưa chọn học phần nào</div>';
    document.querySelectorAll("input[data-partial]").forEach(box => { box.indeterminate = true; });
  }

  const nameKey = c => String(c.courseName ?? "").normalize("NFC").trim().replace(/\s+/gu, " ").toLocaleLowerCase("vi");

  // Old imports remain editable. Catalog records take priority when reserving names.
  function courseNames(excludeId) {
    const owners = new Map(), issues = new Map();
    for (const c of [...allCatalogCourses, ...courses]) owners.set(nameKey(c), courseKey(c));
    for (const c of manualCourses) {
      if (excludeId && c.localId === excludeId) continue;
      const official = catalogCourse(courseKey(c));
      const owner = owners.get(nameKey(c));
      if (owner && owner !== courseKey(c)) issues.set(c, "Tên học phần đã thuộc mã " + owner + ".");
      else if (official && nameKey(official) !== nameKey(c)) issues.set(c, "Mã này thuộc học phần " + official.courseName + ".");
      else owners.set(nameKey(c), courseKey(c));
    }
    return {owners, issues};
  }

  function nameConflict(incoming, excludeId) {
    const {owners, issues} = courseNames(excludeId);
    for (const draft of incoming) {
      const code = courseKey(draft), owner = owners.get(nameKey(draft));
      if (owner && owner !== code) return "Tên “" + draft.courseName + "” đã thuộc mã " + owner + ". Không thể dùng mã " + code + ".";
      if ([...issues.keys()].some(c => courseKey(c) === code)) return "Hãy sửa học phần cũ có mã " + code + " trước khi thêm lớp.";
      owners.set(nameKey(draft), code);
    }
    return "";
  }

  function mergeManualCourses(incoming) {
    let added = 0, skipped = 0;
    for (const draft of incoming) {
      const code = courseKey(draft);
      let stored = manualCourses.find(c => courseKey(c) === code);
      const official = catalogCourse(code);
      const known = availableFor(official);
      for (const section of draft.sections) {
        if (isSelected(draft, section)) { skipped++; continue; }
        const exists = s => sectionKey(s) === sectionKey(section);
        if (!known.some(exists) && !stored?.sections.some(exists)) {
          if (!stored) {
            stored = { ...draft, courseCode: code, courseName: official?.courseName ?? draft.courseName,
              credits: official?.credits ?? draft.credits, sections: [] };
            manualCourses.push(stored);
          }
          stored.sections.push(section);
        }
        selectSections(draft, [section], true);
        added++;
      }
    }
    if (added) {
      persistManualCourses();
      selectionChanged();
    }
    toast(`Đã chọn thêm ${added} lớp.` + (skipped ? ` Bỏ qua ${skipped} lớp đã chọn.` : ""));
  }

  function detachManual(course) {
    const official = new Set(availableFor(catalogCourse(courseKey(course))).map(sectionKey));
    selectSections(course, course.sections.filter(s => !official.has(sectionKey(s))), false);
  }

  function switchScheduleSource(source) {
    scheduleSource = source;
    $("sourceCatalog").classList.toggle("active", source === "catalog");
    $("sourceManual").classList.toggle("active", source === "manual");
    $("sourceCatalog").setAttribute("aria-selected", String(source === "catalog"));
    $("sourceManual").setAttribute("aria-selected", String(source === "manual"));
    $("catalogPanel").hidden = source !== "catalog";
    $("manualPanel").hidden = source !== "manual";
    renderStep1();
    setStatus(source === "catalog" ? "Danh mục SmartEdu" : "Nguồn học phần thủ công",
      "Hai tab dùng chung danh sách đã chọn. Chọn cả môn hoặc từng lớp, mỗi môn chỉ tính tín chỉ một lần.");
  }

  function renderManualCourses() {
    const query = $("manualCourseSearch").value.trim().toLocaleLowerCase("vi");
    const {issues} = courseNames();
    const filtered = manualCourses.filter(course => `${course.courseCode} ${course.courseName}`.toLocaleLowerCase("vi").includes(query));
    $("manualCourseList").innerHTML = filtered.length ? filtered.map(course => `
      <div class="manual-course-row" data-manual-course="${esc(course.localId)}">
        ${issues.has(course) ? "" : courseControl(course, course.sections)}
        <span class="c-bar" style="background:var(--primary)"></span>
        <div class="manual-course-main">
          <div class="manual-course-title"><b>${esc(course.courseCode)} · ${esc(course.courseName)}</b><small>${esc(course.credits)} tín chỉ · ${(course.sections || []).length} lớp</small></div>
          ${issues.has(course) ? "<strong>" + esc(issues.get(course)) + " Hãy sửa mã hoặc tên trước khi chọn.</strong>" : ""}
          <div class="manual-section-list">${(course.sections || []).map(section => {
            const schedule = (section.meetings || []).map(meeting => `${weekDayLabel(meeting.weekday)} ${formatMeetingTime(meeting)}`).join("; ");
            return `<div class="manual-section-summary">${issues.has(course) ? "" : sectionControl(course, section)} <b>${esc(section.sectionCode)}</b>${section.className ? ` · ${esc(section.className)}` : ""} · ${esc(schedule || "Chưa có lịch")} · ${esc(section.instructorName || "Chưa có giảng viên")} · ${esc(section.roomName || "Chưa có phòng")}${section.campusName ? ` · ${esc(section.campusName)}` : ""}</div>`;
          }).join("")}</div>
        </div>
        <div class="manual-course-actions"><button type="button" data-edit-manual="${esc(course.localId)}">Sửa</button><button type="button" data-delete-manual="${esc(course.localId)}">Xóa</button></div>
      </div>`).join("") : `<div class="empty-state">${manualCourses.length ? "Không tìm thấy học phần." : "Chưa có dữ liệu. Nhập tệp Excel/CSV hoặc thêm học phần thủ công."}</div>`;
  }

  function blankManualMeeting() { return { weekday: 2, startPeriod: 1, endPeriod: 3 }; }
  function blankManualSection(index = 1) {
    return { sectionCode: `LHP-${index}`, className: `Lớp ${index}`, instructorName: "", roomName: "", campusName: "", meetings: [blankManualMeeting()] };
  }

  function renderManualEditor() {
    if (!manualDraft) return;
    $("manualCourseTitle").textContent = manualEditingId ? "Sửa học phần thủ công" : "Thêm học phần thủ công";
    $("manualCourseCode").value = manualDraft.courseCode || "";
    $("manualCourseName").value = manualDraft.courseName || "";
    $("manualCourseCredits").value = manualDraft.credits || 3;
    const dayOptions = days.map((label, index) => `<option value="${index + 1}">${label}</option>`).join("");
    $("manualSectionList").innerHTML = (manualDraft.sections || []).map((section, sectionIndex) => `
      <div class="manual-section-editor" data-section-index="${sectionIndex}">
        <div class="manual-section-editor-head"><b>Lớp học phần ${sectionIndex + 1}</b><button type="button" data-remove-manual-section="${sectionIndex}">Xóa lớp</button></div>
        <div class="manual-section-fields">
          <div><label>Mã lớp học phần</label><input data-section-field="sectionCode" value="${esc(section.sectionCode)}" placeholder="CS101.01"></div>
          <div><label>Tên lớp</label><input data-section-field="className" value="${esc(section.className)}" placeholder="Lớp 01A"></div>
          <div><label>Giảng viên</label><input data-section-field="instructorName" value="${esc(section.instructorName)}" placeholder="Họ tên giảng viên"></div>
          <div><label>Số phòng</label><input data-section-field="roomName" value="${esc(section.roomName)}" placeholder="A.302"></div>
          <div><label>Cơ sở</label><input data-section-field="campusName" value="${esc(section.campusName)}" placeholder="Cơ sở 1"></div>
        </div>
        <div class="manual-meetings-title">Các buổi học trong tuần</div>
        ${(section.meetings || []).map((meeting, meetingIndex) => `
          <div class="manual-meeting-row" data-meeting-index="${meetingIndex}">
            <div><label>Thứ</label><select data-meeting-field="weekday">${dayOptions.replace(`value="${Number(meeting.weekday) || 2}"`, `value="${Number(meeting.weekday) || 2}" selected`)}</select></div>
            <div><label>Tiết bắt đầu</label><input data-meeting-field="startPeriod" type="number" min="1" max="12" value="${esc(meeting.startPeriod)}"></div>
            <div><label>Tiết kết thúc</label><input data-meeting-field="endPeriod" type="number" min="1" max="12" value="${esc(meeting.endPeriod)}"></div>
            <div><label>Giờ bắt đầu</label><input data-meeting-field="startTime" type="time" value="${esc(meeting.startTime || periodToTime(meeting.startPeriod))}"></div>
            <div><label>Giờ kết thúc</label><input data-meeting-field="endTime" type="time" value="${esc(meeting.endTime || periodToTime(meeting.endPeriod, true))}"></div>
            <button type="button" data-remove-manual-meeting="${sectionIndex}:${meetingIndex}" aria-label="Xóa buổi học">Xóa</button>
          </div>`).join("")}
        <button type="button" class="manual-meeting-add" data-add-manual-meeting="${sectionIndex}">+ Thêm buổi học</button>
      </div>`).join("");
  }

  function snapshotManualDraft() {
    if (!manualDraft) return;
    manualDraft.courseCode = $("manualCourseCode").value.trim().toUpperCase();
    manualDraft.courseName = $("manualCourseName").value.trim();
    manualDraft.credits = Number($("manualCourseCredits").value);
    manualDraft.sections = [...$("manualSectionList").querySelectorAll(".manual-section-editor")].map(sectionNode => ({
      sectionCode: sectionNode.querySelector('[data-section-field="sectionCode"]').value.trim().toUpperCase(),
      className: sectionNode.querySelector('[data-section-field="className"]').value.trim(),
      instructorName: sectionNode.querySelector('[data-section-field="instructorName"]').value.trim(),
      roomName: sectionNode.querySelector('[data-section-field="roomName"]').value.trim(),
      campusName: sectionNode.querySelector('[data-section-field="campusName"]').value.trim(),
      meetings: [...sectionNode.querySelectorAll(".manual-meeting-row")].map(meetingNode => ({
        weekday: Number(meetingNode.querySelector('[data-meeting-field="weekday"]').value),
        startPeriod: Number(meetingNode.querySelector('[data-meeting-field="startPeriod"]').value),
        endPeriod: Number(meetingNode.querySelector('[data-meeting-field="endPeriod"]').value),
        startTime: meetingNode.querySelector('[data-meeting-field="startTime"]').value,
        endTime: meetingNode.querySelector('[data-meeting-field="endTime"]').value
      }))
    }));
  }

  function openManualEditor(localId = null) {
    manualEditingId = localId;
    const found = manualCourses.find(course => course.localId === localId);
    manualDraft = found ? JSON.parse(JSON.stringify(found)) : {
      localId: newLocalId("course"), courseCode: "", courseName: "", credits: 3,
      sections: [blankManualSection((manualCourses.length % 9) + 1)]
    };
    renderManualEditor();
    openOverlay("manualCourseOverlay");
    setTimeout(() => $("manualCourseCode").focus(), 40);
  }

  function closeManualEditor() {
    closeOverlay("manualCourseOverlay");
    manualDraft = null;
    manualEditingId = null;
  }

  function saveManualCourse() {
    snapshotManualDraft();
    const draft = {...manualDraft};
    const conflict = nameConflict([draft], manualEditingId);
    if (conflict) return toast(conflict);
    const official = catalogCourse(courseKey(draft));
    if (manualEditingId && official && nameKey(official) !== nameKey(draft)) return toast("Tên theo danh mục là " + official.courseName + ".");
    const existing = catalogCourse(courseKey(draft)) || manualCourses.find(c => courseKey(c) === courseKey(draft));
    if (!manualEditingId && existing) {
      draft.courseName = existing.courseName;
      draft.credits = existing.credits;
    }
    if (!draft.courseCode || !draft.courseName || !(draft.credits > 0) || draft.credits > 30) return toast("Nhập mã, tên học phần và số tín chỉ hợp lệ.");
    if (!draft.sections.length) return toast("Thêm ít nhất một lớp học phần.");
    const duplicateCourse = manualCourses.find(course => courseKey(course) === courseKey(draft) && course.localId !== manualEditingId);
    if (manualEditingId && duplicateCourse) return toast("Mã học phần này đã có trong danh sách.");
    if (!manualEditingId) {
      const fresh = draft.sections.filter(section => !isSelected(draft,section));
      if (!fresh.length) {
        closeManualEditor();
        return toast("Các lớp này đã được chọn. Dữ liệu hiện có được giữ nguyên.");
      }
      draft.sections = fresh;
    }
    const sectionCodes = new Set();
    for (const section of draft.sections) {
      if (!section.sectionCode || !section.className || !section.instructorName || !section.roomName) return toast("Mỗi lớp cần có mã lớp, tên lớp, giảng viên và số phòng.");
      if (manualEditingId && sectionCodes.has(section.sectionCode)) return toast(`Mã lớp ${section.sectionCode} đang bị lặp trong học phần.`);
      sectionCodes.add(section.sectionCode);
      if (!section.meetings.length) return toast(`Lớp ${section.sectionCode} cần có ít nhất một buổi học.`);
      for (const meeting of section.meetings) {
        if (meeting.weekday < 1 || meeting.weekday > 7 || meeting.startPeriod < 1 || meeting.startPeriod > 12 || meeting.endPeriod > 12 || meeting.endPeriod < meeting.startPeriod) {
          return toast(`Kiểm tra thứ và tiết học của lớp ${section.sectionCode}.`);
        }
        const startMinutes = timeToMinutes(meeting.startTime), endMinutes = timeToMinutes(meeting.endTime);
        if (Number.isFinite(startMinutes) && Number.isFinite(endMinutes) && endMinutes <= startMinutes) return toast(`Giờ kết thúc phải sau giờ bắt đầu ở lớp ${section.sectionCode}.`);
      }
      for (let left = 0; left < section.meetings.length; left++) for (let right = left + 1; right < section.meetings.length; right++) {
        if (Number(section.meetings[left].weekday) === Number(section.meetings[right].weekday) && meetingIntervalsOverlap(section.meetings[left], section.meetings[right])) {
          return toast(`Các buổi học của lớp ${section.sectionCode} đang bị trùng giờ.`);
        }
      }
    }
    if (!manualEditingId) {
      mergeManualCourses([draft]);
    } else {
      const original = manualCourses.find(c => c.localId === manualEditingId);
      const retained = draft.sections.filter(s => isSelected(original, s)
        || !original.sections.some(old => sectionKey(old) === sectionKey(s)));
      detachManual(original);
      manualCourses = manualCourses.map(c => c === original ? draft : c);
      selectSections(draft, retained, true);
      persistManualCourses();
      selectionChanged();
      toast("Đã cập nhật học phần.");
    }
    closeManualEditor();
  }

  function removeManualCourse(localId) {
    const course = manualCourses.find(item => item.localId === localId);
    if (!course || !window.confirm(`Xóa học phần ${course.courseCode} khỏi danh sách nhập tay?`)) return;
    manualCourses = manualCourses.filter(item => item.localId !== localId);
    detachManual(course);
    persistManualCourses();
    selectionChanged();
    toast("Đã xóa học phần.");
  }

  function normalizeHeader(value) {
    return String(value || "").trim().toLocaleLowerCase("vi").normalize("NFD")
      .replace(/[\u0300-\u036f]/g, "").replace(/đ/g, "d").replace(/[^a-z0-9]/g, "");
  }

  const columnAliases = {
    courseCode: ["mahocphan", "coursecode", "mamon", "mamh", "mahp"],
    courseName: ["tenhocphan", "coursename", "tenmon", "tenhp"],
    credits: ["tinchi", "credits", "sotinchi"],
    sectionCode: ["malophocphan", "sectioncode", "malop", "maLHP".toLowerCase()],
    className: ["tenlop", "classname", "tenlophocphan"],
    weekday: ["thu", "weekday", "ngayhoc"],
    startPeriod: ["tietbatdau", "startperiod"],
    endPeriod: ["tietketthuc", "endperiod"],
    startTime: ["giobatdau", "starttime"],
    endTime: ["gioketthuc", "endtime"],
    instructorName: ["giangvien", "instructor", "tengiangvien"],
    roomName: ["sophong", "phonghoc", "room", "roomname"],
    campusName: ["coso", "campus", "campusname"]
  };

  function parseCsvRows(text) {
    const firstLine = String(text).split(/\r?\n/).find(line => line.trim()) || "";
    const delimiter = (firstLine.match(/;/g) || []).length > (firstLine.match(/,/g) || []).length ? ";" : ",";
    const rows = [];
    let row = [], cell = "", quoted = false;
    const source = String(text).replace(/^\uFEFF/, "");
    for (let i = 0; i < source.length; i++) {
      const ch = source[i];
      if (ch === '"') {
        if (quoted && source[i + 1] === '"') { cell += '"'; i++; }
        else quoted = !quoted;
      } else if (!quoted && ch === delimiter) { row.push(cell); cell = ""; }
      else if (!quoted && (ch === "\n" || ch === "\r")) {
        if (ch === "\r" && source[i + 1] === "\n") i++;
        row.push(cell); cell = "";
        rows.push(row);
        row = [];
      } else cell += ch;
    }
    if (quoted) throw new Error("Tệp CSV thiếu dấu ngoặc kép đóng. Hãy kiểm tra lại tệp.");
    row.push(cell);
    if (row.some(value => String(value).trim())) rows.push(row);
    return rows;
  }

  function columnIndexFor(headers, field) {
    return headers.findIndex(header => columnAliases[field].includes(normalizeHeader(header)));
  }

  function extractGrid(rows) {
    const headerIndex = rows.findIndex(row => columnIndexFor(row, "courseCode") >= 0 && columnIndexFor(row, "sectionCode") >= 0);
    if (headerIndex < 0) throw new Error("Không tìm thấy hàng tiêu đề mã học phần và mã lớp học phần.");
    const headers = rows[headerIndex].map(value => String(value || "").trim());
    const indices = Object.fromEntries(Object.keys(columnAliases).map(field => [field, columnIndexFor(headers, field)]));
    return rows.slice(headerIndex + 1).map((row, offset) => ({
      rowNumber: row.rowNumber || headerIndex + offset + 2,
      ...Object.fromEntries(Object.entries(indices).map(([field, index]) =>
        [field, index < 0 ? "" : String(row[index] ?? "").trim()]))
    })).filter(({rowNumber, ...values}) => Object.values(values).some(Boolean));
  }

  function xlsxColumnIndex(reference) {
    const letters = String(reference || "").replace(/[0-9]/g, "").toUpperCase();
    let result = 0;
    for (const letter of letters) result = result * 26 + letter.charCodeAt(0) - 64;
    return result - 1;
  }

  async function readXlsxRows(file) {
    const archive = new Uint8Array(await file.arrayBuffer());
    const view = new DataView(archive.buffer, archive.byteOffset, archive.byteLength);
    let eocd = -1;
    for (let pos = archive.length - 22; pos >= Math.max(0, archive.length - 65558); pos--) {
      if (view.getUint32(pos, true) === 0x06054b50) { eocd = pos; break; }
    }
    if (eocd < 0) throw new Error("Tệp Excel không có cấu trúc .xlsx hợp lệ.");
    const entries = new Map();
    const total = view.getUint16(eocd + 10, true);
    let cursor = view.getUint32(eocd + 16, true);
    const decoder = new TextDecoder("utf-8");
    for (let i = 0; i < total; i++) {
      if (view.getUint32(cursor, true) !== 0x02014b50) break;
      const method = view.getUint16(cursor + 10, true);
      const compressedSize = view.getUint32(cursor + 20, true);
      const nameLength = view.getUint16(cursor + 28, true);
      const extraLength = view.getUint16(cursor + 30, true);
      const commentLength = view.getUint16(cursor + 32, true);
      const localOffset = view.getUint32(cursor + 42, true);
      const name = decoder.decode(archive.slice(cursor + 46, cursor + 46 + nameLength));
      const localNameLength = view.getUint16(localOffset + 26, true);
      const localExtraLength = view.getUint16(localOffset + 28, true);
      const dataOffset = localOffset + 30 + localNameLength + localExtraLength;
      const compressed = archive.slice(dataOffset, dataOffset + compressedSize);
      let data;
      if (method === 0) data = compressed;
      else if (method === 8 && typeof DecompressionStream !== "undefined") {
        const stream = new Blob([compressed]).stream().pipeThrough(new DecompressionStream("deflate-raw"));
        data = new Uint8Array(await new Response(stream).arrayBuffer());
      } else throw new Error("Trình duyệt không hỗ trợ giải nén tệp Excel này. Hãy lưu thành CSV UTF-8 rồi nhập lại.");
      entries.set(name, decoder.decode(data));
      cursor += 46 + nameLength + extraLength + commentLength;
    }
    const parser = new DOMParser();
    const workbookXml = entries.get("xl/workbook.xml");
    const relsXml = entries.get("xl/_rels/workbook.xml.rels");
    if (!workbookXml || !relsXml) throw new Error("Không đọc được danh sách trang tính trong tệp Excel.");
    const workbookDoc = parser.parseFromString(workbookXml, "application/xml");
    const relsDoc = parser.parseFromString(relsXml, "application/xml");
    const sheet = workbookDoc.getElementsByTagName("sheet")[0];
    if (!sheet) throw new Error("Tệp Excel không có trang tính dữ liệu.");
    const relationshipId = sheet.getAttribute("r:id") || sheet.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id");
    const relationship = [...relsDoc.getElementsByTagName("Relationship")].find(item => item.getAttribute("Id") === relationshipId);
    if (!relationship) throw new Error("Không tìm được trang tính đầu tiên trong tệp Excel.");
    let sheetPath = relationship.getAttribute("Target").replace(/^\//, "");
    if (!sheetPath.startsWith("xl/")) sheetPath = `xl/${sheetPath}`;
    const sheetXml = entries.get(sheetPath);
    if (!sheetXml) throw new Error("Không đọc được dữ liệu trang tính đầu tiên.");
    const sharedXml = entries.get("xl/sharedStrings.xml");
    const shared = sharedXml ? [...parser.parseFromString(sharedXml, "application/xml").getElementsByTagName("si")].map(si => [...si.getElementsByTagName("t")].map(t => t.textContent).join("")) : [];
    const doc = parser.parseFromString(sheetXml, "application/xml");
    return [...doc.getElementsByTagName("row")].map(rowNode => {
      const cells = [...rowNode.getElementsByTagName("c")];
      const row = [];
      cells.forEach(cell => {
        const index = xlsxColumnIndex(cell.getAttribute("r"));
        const type = cell.getAttribute("t");
        const valueNode = cell.getElementsByTagName("v")[0];
        let value = valueNode ? valueNode.textContent : "";
        if (type === "s") value = value ? shared[Number(value)] || "" : "";
        else if (type === "inlineStr") value = [...cell.getElementsByTagName("t")].map(t => t.textContent).join("");
        row[index] = value;
      });
      row.rowNumber = Number(rowNode.getAttribute("r"));
      return row;
    });
  }

  function parseWeekday(value) {
    const text = normalizeHeader(value);
    if (/^(cn|chunhat|sunday|sun)$/.test(text)) return 1;
    const vietnameseDay = text.match(/^thu([2-7])$/);
    if (vietnameseDay) return Number(vietnameseDay[1]);
    const shortDay = text.match(/^t([2-7])$/);
    if (shortDay) return Number(shortDay[1]);
    const numericDay = text.match(/^([1-7])$/);
    return numericDay ? Number(numericDay[1]) : NaN;
  }

  function timeToMinutes(value) {
    const numeric = Number(value);
    if (String(value || "").trim() && Number.isFinite(numeric) && numeric >= 0 && numeric < 1) return Math.round(numeric * 24 * 60);
    const match = String(value || "").match(/(\d{1,2})[:h](\d{2})/i);
    return match ? Number(match[1]) * 60 + Number(match[2]) : NaN;
  }

  function normalizeTimeValue(value) {
    const text = String(value || "").trim();
    const minutes = timeToMinutes(text);
    if (!Number.isFinite(minutes)) return text;
    return `${String(Math.floor(minutes / 60)).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`;
  }

  function periodsFromTimes(startValue, endValue) {
    const start = timeToMinutes(startValue), end = timeToMinutes(endValue);
    if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) return null;
    const boundaries = periodClock.map(timeToMinutes);
    let startPeriod = boundaries.findIndex((value, index) => index < 12 && start >= value && start < boundaries[index + 1]);
    let endPeriod = -1;
    for (let i = 0; i < 12; i++) if (end > boundaries[i] && end <= boundaries[i + 1]) endPeriod = i + 1;
    if (startPeriod < 0 || endPeriod < startPeriod + 1) return null;
    return { startPeriod: startPeriod + 1, endPeriod };
  }

  function normalizeImportedRows(rows) {
    const records = extractGrid(rows);
    if (!records.length) throw new Error("Tệp không có dòng học phần/lớp học phần.");
    const coursesByCode = new Map(), skipped = [];
    const {owners, issues} = courseNames();
    const blocked = new Set([...issues.keys()].map(courseKey));
    const required = {
      courseCode: "mã học phần", courseName: "tên học phần", credits: "số tín chỉ",
      sectionCode: "mã lớp", className: "tên lớp", weekday: "thứ",
      instructorName: "giảng viên", roomName: "số phòng"
    };

    function addRow(record) {
      const missing = Object.keys(required).filter(key => !record[key]).map(key => required[key]);
      if (!(record.startPeriod && record.endPeriod) && !(record.startTime && record.endTime)) {
        missing.push("tiết hoặc giờ bắt đầu và kết thúc");
      }
      if (missing.length) return "Thiếu " + missing.join(", ") + ".";
      const courseCode = normalizedCode(record.courseCode);
      const courseName = record.courseName;
      const sectionCode = normalizedCode(record.sectionCode);
      const credits = Number(record.credits.replace(",", "."));
      if (!(credits > 0 && credits <= 30)) return "Số tín chỉ phải lớn hơn 0 và không quá 30.";
      const weekday = parseWeekday(record.weekday);
      if (!Number.isInteger(weekday)) return "Thứ không hợp lệ.";
      const validTime = value => /^(?:[01]?\d|2[0-3])[:h][0-5]\d$/i.test(value)
        || (value !== "" && Number(value) >= 0 && Number(value) < 1);
      if ((record.startTime || record.endTime) && (!validTime(record.startTime) || !validTime(record.endTime)
          || timeToMinutes(record.endTime) <= timeToMinutes(record.startTime))) {
        return "Giờ học không hợp lệ hoặc giờ kết thúc không sau giờ bắt đầu.";
      }
      const startTime = normalizeTimeValue(record.startTime), endTime = normalizeTimeValue(record.endTime);
      let startPeriod = Number(record.startPeriod), endPeriod = Number(record.endPeriod);
      if (!record.startPeriod && !record.endPeriod) {
        const derived = periodsFromTimes(startTime, endTime);
        if (!derived) return "Không xác định được tiết học từ khung giờ.";
        ({startPeriod, endPeriod} = derived);
      }
      if (!Number.isInteger(startPeriod) || !Number.isInteger(endPeriod)
          || startPeriod < 1 || endPeriod > 12 || endPeriod < startPeriod) {
        return "Tiết học phải từ 1 đến 12 và tiết kết thúc không trước tiết bắt đầu.";
      }

      const key = nameKey(record), owner = owners.get(key);
      if (owner && owner !== courseCode) return "Tên học phần đã thuộc mã " + owner + ".";
      if (blocked.has(courseCode)) return "Hãy sửa dữ liệu cũ có mã " + courseCode + " trước khi nhập.";
      const official = catalogCourse(courseCode);
      const stored = manualCourses.find(c => courseKey(c) === courseCode);
      const current = coursesByCode.get(courseCode);
      const known = current || official || stored;
      if (known && nameKey(known) !== key) return "Trùng mã " + courseCode + " với môn " + known.courseName + ".";
      if (known && Number(known.credits) !== credits) return "Số tín chỉ không khớp với học phần " + courseCode + ".";
      if (selection.get(courseCode)?.has(sectionCode)) return "Lớp " + sectionCode + " của " + courseCode + " đã được chọn.";

      const course = current || {
        localId: newLocalId("course"), courseCode, courseName, credits, sectionsByCode: new Map()
      };
      const section = course.sectionsByCode.get(sectionCode) || {
        sectionCode, className: record.className, instructorName: record.instructorName,
        roomName: record.roomName, campusName: record.campusName, meetings: []
      };
      if (["className", "instructorName", "roomName", "campusName"].some(field => section[field] !== record[field])) {
        return "Thông tin lớp " + sectionCode + " không khớp với buổi đã nhập.";
      }
      const meeting = {weekday, startPeriod, endPeriod, startTime, endTime};
      const overlap = section.meetings.find(m => m.weekday === weekday && meetingIntervalsOverlap(m, meeting));
      if (overlap) return (overlap.startPeriod === startPeriod && overlap.endPeriod === endPeriod
        ? "Trùng buổi học của lớp " : "Trùng giờ với buổi khác của lớp ") + sectionCode + ".";
      // Reserve a name, code and meeting only after every check has passed.
      section.meetings.push(meeting);
      course.sectionsByCode.set(sectionCode, section);
      coursesByCode.set(courseCode, course);
      owners.set(key, courseCode);
    }

    for (const record of records) {
      const reason = addRow(record);
      if (reason) skipped.push("Dòng " + record.rowNumber + " — " + reason);
    }
    const imported = [...coursesByCode.values()].map(({sectionsByCode, ...course}) =>
      ({...course, sections: [...sectionsByCode.values()]}));
    return {imported, skipped, total: records.length};
  }

  async function importManualCourses(file) {
    const report = $("manualImportReport");
    report.hidden = true;
    try {
      const rows = file.name.toLocaleLowerCase().endsWith(".csv")
        ? parseCsvRows(await file.text())
        : await readXlsxRows(file);
      const {imported, skipped, total} = normalizeImportedRows(rows);
      if (imported.length) mergeManualCourses(imported);
      if (skipped.length) {
        const message = "Đã nhập " + (total - skipped.length) + "/" + total + " dòng. Đã bỏ qua " + skipped.length + " dòng.";
        report.querySelector("summary").textContent = message;
        report.querySelector("ul").replaceChildren(...skipped.map(text => {
          const item = document.createElement("li");
          item.textContent = text;
          return item;
        }));
        report.hidden = false;
        report.open = true;
        toast(message);
      }
    } catch (error) { toast(error.message || "Không đọc được tệp học phần."); }
  }

  function colorFor(courseId) {
    const numeric = Number(courseId) || String(courseId).split("").reduce((sum, char) => sum + char.charCodeAt(0), 0);
    return colors[Math.abs(numeric) % colors.length];
  }

  function showCreditPreview() {
    const box = $("creditPreview");
    const chosen = selectedCourses();
    const manual = !chosen.some(c => c.id != null);
    if (!chosen.length) { box.textContent = ""; return; }
    if (!manual && !prerequisiteCheck) {
      box.textContent = prerequisiteCheckError || "Đang kiểm tra điều kiện tiên quyết…";
      return;
    }
    const issues = manual ? [] : prerequisiteCheck.ineligibleCourses || [];
    const blocked = new Set(issues.map(c => Number(c.courseId)));
    const eligible = chosen.reduce((sum,c) => sum + (blocked.has(Number(c.courseId ?? c.id)) ? 0 : Number(c.credits || 0)),0);
    const min = Number($("minCr").value || 12);
    const max = Number($("maxCr").value || 25);
    const delta = eligible < min ? `Thiếu ${min-eligible}` : eligible > max ? `Vượt ${eligible-max}` : "Trong giới hạn";
    box.style.color = issues.length || eligible<min || eligible>max ? "#903708" : "#116047";
    box.style.whiteSpace = "pre-line";
    box.textContent = [
      `${eligible} tín chỉ có thể xếp lịch.`,
      ...chosen.filter(c => c.id == null).map(c => c.courseCode + ": ngoài danh mục, chưa xác minh tiên quyết."),
      `${delta} (${min}–${max} tín chỉ).`,
      ...issues.map(c => `${c.courseName}: ${c.missingPrerequisites?.length
        ? "cần hoàn thành " + c.missingPrerequisites.map(p=>p.courseName).join(", ") : c.reason}`)
    ].join("\n");
  }

  function renderStep1() {
    showCreditPreview();
    const query = $("schCourseSearch").value.trim().toLocaleLowerCase("vi");
    const filtered = courses.filter(course => `${course.courseCode} ${course.courseName}`.toLocaleLowerCase("vi").includes(query));
    $("schCourseList").innerHTML = filtered.length ? filtered.map(course => {
      const availableSections = availableFor(course);
      const available = availableSections.length;
      const count = selection.get(courseKey(course))?.size || 0;
      const selected = count > 0;
      const expanded = expandedCatalogCourseIds.has(Number(course.id));
      const sectionListId = `catalog-sections-${Number(course.id)}`;
      const sectionRows = availableSections.map(section => {
        const meetings = (section.meetings || []).map(meeting => {
          const room = [meeting.roomCode, meeting.roomName, meeting.campusName].filter(Boolean).join(" · ");
          return `<div class="catalog-meeting"><span>${esc(weekDayLabel(meeting.weekday))} · ${esc(formatMeetingTime(meeting))}</span><span>${esc(room || "Chưa phân phòng")}</span></div>`;
        }).join("") || `<div class="catalog-meeting"><span>Chưa xếp lịch</span><span>Chưa phân phòng</span></div>`;
        const remaining = Math.max(0, Number(section.maxCapacity || 0) - Number(section.currentEnrollment || 0));
        return `<div class="catalog-section-card">
          <div class="catalog-section-main">${sectionControl(course, section)}<b>${esc(section.sectionCode)}</b><span>${esc(section.instructorName || "Chưa phân công giảng viên")}</span></div>
          <div class="catalog-section-meta">${meetings}<span class="catalog-section-seats">Còn ${remaining}/${esc(section.maxCapacity)} chỗ</span></div>
        </div>`;
      }).join("");
      return `<div class="catalog-course-item ${selected ? "picked" : ""}">
        <label class="c-row ${selected ? "picked" : ""}" data-id="${course.id}">
          ${courseControl(course, availableSections)}
          <span class="c-bar" style="background:var(--primary)"></span>
          <span class="c-info"><b>${esc(course.courseName)}</b><small>${esc(course.courseCode)} · ${available} lớp còn chỗ${count ? " · Đã chọn " + count + " lớp" : ""}</small></span>
          <span class="c-cr">${esc(course.credits)} tín chỉ</span>
        </label>
        <button type="button" class="catalog-section-toggle" data-toggle-course-sections="${Number(course.id)}" aria-expanded="${expanded}" aria-controls="${sectionListId}">
          ${expanded ? "Ẩn danh sách lớp" : `Xem danh sách lớp (${available})`} <span aria-hidden="true">${expanded ? "⌃" : "⌄"}</span>
        </button>
        <div class="catalog-section-list" id="${sectionListId}" ${expanded ? "" : "hidden"}>${sectionRows || `<div class="empty-state">Học phần này hiện chưa có lớp còn chỗ.</div>`}</div>
      </div>`;
    }).join("") : `<div class="empty-state">${courses.length ? "Không tìm thấy học phần phù hợp." : "Học kỳ này chưa có học phần mở."}</div>`;

    renderManualCourses();
    const chosen = selectedCourses();
    const credits = chosen.reduce((sum, course) => sum + Number(course.credits || 0), 0);
    $("selCourseNum").textContent = chosen.length;
    $("selCreditNum").textContent = credits;
    $("validStat").textContent = scheduleSource === "manual"
      ? `${manualCourses.length} học phần đã nhập`
      : `${courses.length} học phần từ danh mục`;
    $("donutFg").style.strokeDashoffset = 314.16 * (1 - Math.min(1, credits / 25));
    renderSelected(chosen);
  }

  function renderDoneCourses() {
    const editingRecord = academicRecords.find(record => Number(record.recordId) === Number(editingAcademicRecordId));
    const courseOptions = [...allCatalogCourses];
    academicRecords.forEach(record => {
      if (!courseOptions.some(course => Number(course.id) === Number(record.courseId))) {
        courseOptions.push({ id: record.courseId, courseCode: record.courseCode, courseName: record.courseName });
      }
    });
    courseOptions.sort((left, right) => String(left.courseCode).localeCompare(String(right.courseCode)));
    const courseOptionsHtml = courseOptions.map(course => `<option value="${course.id}" ${Number(editingRecord?.courseId) === Number(course.id) ? "selected" : ""}>${esc(course.courseCode)} · ${esc(course.courseName)}</option>`).join("");
    const recordsHtml = academicRecords.length ? academicRecords.map(record => `
      <div class="done-item"><span class="done-ic">${record.resultStatus === "PASSED" ? "✓" : "!"}</span><b>${esc(record.courseName || record.courseCode)}</b>
      <span class="code">${esc(record.courseCode)}</span><span class="grade">${record.resultStatus === "PASSED" ? "Đạt" : "Chưa đạt"}${record.grade == null ? "" : ` · ${esc(record.grade)}`}</span>
      <button type="button" class="btn-outline" data-edit-record="${Number(record.recordId)}">Sửa</button><button type="button" class="btn-danger-soft" data-delete-record="${Number(record.recordId)}">Xóa</button></div>
    `).join("") : `<div class="empty-state">Chưa có kết quả học tập được lưu.</div>`;
    const eligible = prerequisiteCheck && prerequisiteCheck.eligibleCourses || [];
    const issues = prerequisiteCheck && prerequisiteCheck.ineligibleCourses || [];
    const eligibleHtml = eligible.map(course => `
      <div class="done-item"><span class="done-ic">✓</span><b>${esc(course.courseCode)} · ${esc(course.courseName)}</b><span class="grade">Đủ điều kiện</span></div>
    `).join("");
    const issuesHtml = issues.map(course => {
      const missing = (course.missingPrerequisites || [])
        .map(item => `${item.courseName} (${item.courseCode})`);
      const message = missing.length
        ? `Bạn chưa đủ điều kiện đăng ký học phần ${course.courseName} vì chưa hoàn thành học phần tiên quyết: ${missing.join(", ")}.`
        : course.reason;
      return `<div class="tg-row" style="align-items:flex-start"><div class="tg-info"><b>${esc(course.courseCode)} · ${esc(course.courseName)}</b><small style="color:#b42318">${esc(message)}</small></div></div>`;
    }).join("");
    const importErrorsHtml = transcriptImportErrors.length ? `<div style="margin:10px 0;padding:10px 12px;border-radius:10px;background:#fff3f1;color:#9d3025;font-size:12px">${transcriptImportErrors.slice(0, 8).map(error => `<div>Dòng ${esc(error.rowNumber)} · ${esc(error.errorMessage)}</div>`).join("")}${transcriptImportErrors.length > 8 ? `<div>Còn ${transcriptImportErrors.length - 8} lỗi khác.</div>` : ""}</div>` : "";
    $("doneCourseList").innerHTML = `<b style="display:block;margin:4px 0 8px;font-size:13px;color:#273047">Kết quả học tập đã đồng bộ</b>
      <div style="display:grid;grid-template-columns:minmax(190px,2fr) minmax(120px,1fr) minmax(100px,1fr) auto;gap:8px;align-items:end;margin:10px 0 14px">
        <label>Học phần<select id="completedCourseSelect" ${editingRecord ? "disabled" : ""} style="display:block;width:100%;min-height:38px;margin-top:4px">${courseOptionsHtml || "<option value=''>Danh mục chưa tải</option>"}</select></label>
        <label>Kết quả<select id="completedStatusSelect" style="display:block;width:100%;min-height:38px;margin-top:4px"><option value="PASSED" ${editingRecord?.resultStatus === "PASSED" ? "selected" : ""}>Đạt</option><option value="FAILED" ${editingRecord?.resultStatus === "FAILED" ? "selected" : ""}>Chưa đạt</option></select></label>
        <label>Điểm<input id="completedGradeInput" type="number" min="0" max="10" step="0.01" value="${editingRecord?.grade ?? ""}" placeholder="0–10" style="display:block;width:100%;min-height:38px;margin-top:4px"></label>
        <div><button type="button" class="btn-primary" id="saveAcademicRecord">${editingRecord ? "Lưu thay đổi" : "Thêm kết quả"}</button>${editingRecord ? ` <button type="button" class="btn-outline" id="cancelAcademicRecordEdit">Hủy</button>` : ""}</div>
      </div>${recordsHtml}${importErrorsHtml}`
      + (prerequisiteCheck ? `<div style="margin-top:14px"><b style="font-size:13px;color:#273047">Học phần đã kiểm tra điều kiện tiên quyết</b>${eligibleHtml || `<div class="empty-state">Không có học phần đủ điều kiện.</div>`}${issues.length ? `<div style="margin-top:12px"><b style="color:#b42318;font-size:13px">Học phần chưa đủ điều kiện</b>${issuesHtml}</div>` : ""}</div>` : "")
      + (prerequisiteCheckError ? `<div role="alert" style="margin-top:12px;padding:10px 12px;border-radius:10px;background:#fff3f1;color:#9d3025;font-size:12px">${esc(prerequisiteCheckError)}</div>` : "")
      + selectedCourses().filter(c => c.id == null).map(c =>
        `<div class="manual-source-note">${esc(c.courseCode)} ngoài danh mục. Chỉ kiểm tra tín chỉ và trùng lịch.</div>`).join("");
  }

  function setStep(step) {
    currentStep = step;
    document.querySelectorAll(".sch-step").forEach((node, index) => node.classList.toggle("active", index + 1 === step));
    $("schHeadActs").classList.toggle("show", step === 3);
    document.querySelectorAll("#schStepper .st-item").forEach(item => {
      const n = Number(item.dataset.step);
      item.classList.toggle("active", n === step);
      item.classList.toggle("done", n < step);
      item.querySelector(".st-num").textContent = n < step ? "✓" : n;
    });
    $("stLine1").classList.toggle("done", step > 1);
    $("stLine2").classList.toggle("done", step > 2);
    $("mainScroll").scrollTop = 0;
    if (step === 1) renderStep1();
    if (step === 2) renderDoneCourses();
    if (step === 3) {
      renderOptions();
      renderTimetable();
    }
  }

  function semesterLabel(item) {
    return [item.semesterName, item.academicYear].filter(Boolean).join(" · ") || item.semesterCode;
  }

  async function loadSemesterData(semesterId) {
    const requestId = ++semesterRequest;
    const changedTerm = semester && Number(semester.id) !== Number(semesterId);
    semester = semesters.find(item => Number(item.id) === Number(semesterId)) || null;
    scheduleRange = semester;
    planId = null;
    if (changedTerm) selection.clear();
    courses = [];
    catalogSections = [];
    renderStep1();
    expandedCatalogCourseIds = new Set();
    prerequisiteCheck = null;
    prerequisiteCheckError = "";
    prerequisiteCheckRequest++;
    planSettingsLoaded = false;
    options = [];
    activeOptionId = null;
    weeklySchedule = null;
    weekIndex = 0;
    if (!semester) {
      courses = [];
      catalogSections = [];
      renderStep1();
      return;
    }
    setStatus("Đang tải danh mục học kỳ...", "Đang lấy học phần, lớp còn chỗ và lịch học từ Backend.");
    const [courseData, sectionData] = await Promise.all([
      api(`/api/academic/semesters/${semester.id}/courses`),
      api(`/api/academic/semesters/${semester.id}/sections`)
    ]);
    if (requestId !== semesterRequest) return;
    courses = Array.isArray(courseData) ? courseData : [];
    catalogSections = Array.isArray(sectionData) ? sectionData : [];
    if (selection.size) selectionChanged(); else renderStep1();
    setStatus(courses.length ? "Danh mục học kỳ đã tải" : "Không có học phần mở trong học kỳ này",
      courses.length ? "Chọn học phần từ danh mục thật của học kỳ để bắt đầu." : "Hãy chọn học kỳ khác hoặc thử lại sau khi có lớp học phần.");
  }

  async function initializeSchedule() {
    api("/api/schedules/saved").then(remote => {
      savedSchedules = Array.isArray(remote) ? remote : [];
      savedOptionIds.clear();
      savedSchedules.filter(item => !item.manual && item.optionId != null)
        .forEach(item => savedOptionIds.add(Number(item.optionId)));
      renderOptions();
    }).catch(() => {});
    try {
      const [data, catalogData] = await Promise.all([
        api("/api/academic/semesters"),
        api("/api/academic/courses")
      ]);
      semesters = Array.isArray(data) ? data : [];
      allCatalogCourses = Array.isArray(catalogData) ? catalogData : [];
      $("schTerm").innerHTML = semesters.length ? semesters.map(item => `
        <option value="${item.id}">${esc(semesterLabel(item))}</option>`).join("") : `<option value="">Chưa có học kỳ</option>`;
      if (!semesters.length) {
        setStatus("Chưa có học kỳ", "Backend chưa trả về học kỳ để lập thời khóa biểu.", true);
        renderStep1();
        return;
      }
      const defaultSemester = semesters.find(item => String(item.semesterStatus || "").toUpperCase() === "ACTIVE") || semesters[0];
      await loadSemesterData(defaultSemester.id);
    } catch (error) {
      setStatus("Không tải được dữ liệu", error.message, true);
      renderStep1();
    }
  }

  async function syncPlan() {
    const ids = catalogIds();
    if (!ids.length) throw new Error("Vui lòng chọn ít nhất một học phần.");
    if (!planId) {
      const data = await api("/api/registration/plans", {
        method: "POST",
        body: JSON.stringify({ semesterId: semester.id, planName: `Kế hoạch thời khóa biểu - ${semesterLabel(semester)}`, courseIds: ids })
      });
      planId = data.planId;
    } else {
      await api(`/api/registration/plans/${planId}/courses`, { method: "PUT", body: JSON.stringify({ courseIds: ids }) });
    }
    return planId;
  }

  async function loadPlanSettings() {
    const id = await syncPlan();
    const [credit, pref, records] = await Promise.all([
      api(`/api/registration/plans/${id}/credit-limits`),
      api(`/api/registration/plans/${id}/schedule-preferences`),
      api("/api/registration/academic-records")
    ]);
    setAcademicRecords(records);
    if (!planSettingsLoaded) {
      if (credit && credit.configured) {
        $("minCr").value = credit.minCredits;
        $("maxCr").value = credit.maxCredits;
      } else {
        $("minCr").value = $("minCr").min;
        $("maxCr").value = $("maxCr").max;
      }
      const shiftButton = document.querySelector(`#shiftSeg button[data-sh="${String(pref.preferredShift || "any").toLowerCase()}"]`)
        || document.querySelector('#shiftSeg button[data-sh="any"]');
      document.querySelectorAll("#shiftSeg button").forEach(button => button.classList.toggle("active", button === shiftButton));
      $("tgNoSat").checked = Boolean(pref.avoidSaturday);
      $("tgCompact").checked = Boolean(pref.compactDays);
      $("tgNoGap").checked = Boolean(pref.minimizeGaps);
      $("maxGapPeriods").value = pref.maxGapPeriods == null ? "" : String(pref.maxGapPeriods);
      planSettingsLoaded = true;
    }
    updateCreditRange();
    renderDoneCourses();
  }

  function setAcademicRecords(records) {
    academicRecords = Array.isArray(records) ? records : [];
    passedRecords = academicRecords.filter(record => String(record.resultStatus).toUpperCase() === "PASSED");
  }

  async function refreshPrerequisiteCheck() {
    const requestId = ++prerequisiteCheckRequest;
    const courseIds = catalogIds();
    if (!courseIds.length) {
      prerequisiteCheck = null;
      prerequisiteCheckError = "";
      showCreditPreview();
      renderDoneCourses();
      return null;
    }
    try {
      const result = await api("/api/registration/checks/prerequisites", {
        method: "POST", body: JSON.stringify({ courseIds })
      });
      if (!Array.isArray(result?.ineligibleCourses)) throw new Error("Thiếu kết quả kiểm tra từ máy chủ.");
      if (requestId !== prerequisiteCheckRequest) return null;
      prerequisiteCheck = result;
      prerequisiteCheckError = "";
      showCreditPreview();
      renderDoneCourses();
      return result;
    } catch (error) {
      if (requestId === prerequisiteCheckRequest) {
        prerequisiteCheck = null;
        prerequisiteCheckError = `Không kiểm tra được điều kiện tiên quyết: ${error.message}`;
        renderDoneCourses();
        showCreditPreview();
        toast(prerequisiteCheckError);
      }
      return null;
    }
  }

  async function saveAcademicRecord() {
    const courseId = Number($("completedCourseSelect").value);
    const resultStatus = $("completedStatusSelect").value;
    const gradeText = $("completedGradeInput").value.trim();
    const grade = gradeText === "" ? null : Number(gradeText);
    if (!courseId) return toast("Hãy chọn học phần trong danh mục hệ thống.");
    if (grade !== null && (!Number.isFinite(grade) || grade < 0 || grade > 10)) return toast("Điểm số phải nằm trong khoảng 0 đến 10.");
    const button = $("saveAcademicRecord");
    setBusy(button, true, "Đang lưu...");
    try {
      await api("/api/registration/academic-records", {
        method: "POST",
        body: JSON.stringify({ courseId, semesterId: semester?.id || null, grade, resultStatus })
      });
      editingAcademicRecordId = null;
      transcriptImportErrors = [];
      await loadAcademicRecords();
      renderDoneCourses();
      refreshPrerequisiteCheck();
      toast("Đã lưu kết quả học phần vào hồ sơ của bạn.");
    } catch (error) { toast(error.message); }
    finally { setBusy(button, false); }
  }

  async function loadAcademicRecords() {
    const records = await api("/api/registration/academic-records");
    setAcademicRecords(records);
  }

  function updateCreditRange() {
    showCreditPreview();
    const min = Number($("minCr").value || 0);
    const max = Number($("maxCr").value || 0);
    $("crRangeTxt").textContent = min && max ? `${min}–${max} tín chỉ` : "Nhập giới hạn tín chỉ";
    $("crFill").style.left = `${Math.max(0, Math.min(100, ((min - 12) / 13) * 100))}%`;
    $("crFill").style.right = `${Math.max(0, Math.min(100, ((25 - max) / 13) * 100))}%`;
  }

  function enumerateCombinations(courseIds) {
    const chosen = selectedCourses();
    const groups = courseIds.map(id => chosen.find(c => c.id === id)?.sections || []);
    const unavailableIndex = groups.findIndex(group => !group.length);
    if (unavailableIndex >= 0) {
      const course = courses.find(item => Number(item.id) === Number(courseIds[unavailableIndex]));
      throw new Error(`Học phần ${course ? course.courseCode : courseIds[unavailableIndex]} hiện không có lớp còn chỗ.`);
    }
    const result = [];
    function build(index, current) {
      if (result.length >= 10000) return;
      if (index === groups.length) {
        result.push([...current]);
        return;
      }
      for (const section of groups[index]) {
        current.push(section.id);
        build(index + 1, current);
        current.pop();
        if (result.length >= 10000) break;
      }
    }
    build(0, []);
    return result;
  }

  function manualCombinationConflicts(sections) {
    const conflicts = [];
    for (let leftIndex = 0; leftIndex < sections.length; leftIndex++) {
      for (let rightIndex = leftIndex + 1; rightIndex < sections.length; rightIndex++) {
        const left = sections[leftIndex], right = sections[rightIndex];
        for (const a of left.meetings || []) for (const b of right.meetings || []) {
          if (Number(a.weekday) === Number(b.weekday) && meetingIntervalsOverlap(a, b)) {
            const leftTime = `${a.startTime || periodToTime(a.startPeriod)}–${a.endTime || periodToTime(a.endPeriod, true)}`;
            const rightTime = `${b.startTime || periodToTime(b.startPeriod)}–${b.endTime || periodToTime(b.endPeriod, true)}`;
            conflicts.push(`${left.courseCode} · ${left.sectionCode} (${leftTime}) và ${right.courseCode} · ${right.sectionCode} (${rightTime}) trùng ${weekDayLabel(a.weekday)}.`);
          }
        }
      }
    }
    return conflicts;
  }

  function meetingIntervalsOverlap(a, b) {
    const aStart = timeToMinutes(a.startTime), aEnd = timeToMinutes(a.endTime), bStart = timeToMinutes(b.startTime), bEnd = timeToMinutes(b.endTime);
    if ([aStart,aEnd,bStart,bEnd].every(Number.isFinite) && aStart < bEnd && bStart < aEnd) return true;
    return Number(a.startPeriod) <= Number(b.endPeriod) && Number(b.startPeriod) <= Number(a.endPeriod);
  }

  function manualScheduleScore(sections) {
    const meetings = sections.flatMap(section => section.meetings || []);
    const activeDays = new Set(meetings.map(meeting => Number(meeting.weekday)));
    const shift = document.querySelector("#shiftSeg button.active")?.dataset.sh || "any";
    const preferMorning = meetings.filter(meeting => Number(meeting.startPeriod) <= 6).length;
    const preferAfternoon = meetings.filter(meeting => Number(meeting.startPeriod) >= 7 && Number(meeting.startPeriod) <= 10).length;
    const preferEvening = meetings.filter(meeting => Number(meeting.startPeriod) >= 11).length;
    const shiftCounts = { morning: preferMorning, afternoon: preferAfternoon, evening: preferEvening };
    const preferredMeetings = shiftCounts[shift] || 0;
    const shiftContribution = shift === "any" ? 0 : preferredMeetings * 12 - (meetings.length - preferredMeetings) * 8;
    const avoidSaturday = $("tgNoSat").checked;
    const saturdayCount = meetings.filter(meeting => Number(meeting.weekday) === 7).length;
    const saturdayContribution = avoidSaturday ? -saturdayCount * 15 : 0;
    const compactDays = $("tgCompact").checked;
    const freeDays = Math.max(0, 7 - activeDays.size);
    const compactContribution = compactDays ? Math.min(2, freeDays) * 5 : 0;
    const gaps = [];
    for (let day = 1; day <= 7; day++) {
      const dayMeetings = meetings.filter(meeting => Number(meeting.weekday) === day).sort((a, b) => a.startPeriod - b.startPeriod);
      for (let i = 1; i < dayMeetings.length; i++) {
        const gap = Math.max(0, Number(dayMeetings[i].startPeriod) - Number(dayMeetings[i - 1].endPeriod) - 1);
        if (gap > 0) gaps.push(gap);
      }
    }
    const gapPeriods = gaps.reduce((sum, gap) => sum + gap, 0);
    const gapContribution = $("tgNoGap").checked ? -gapPeriods * 4 : 0;
    const maxGapValue = $("maxGapPeriods").value;
    const maxGapPeriods = maxGapValue === "" ? null : Number(maxGapValue);
    const excessGapPeriods = maxGapPeriods == null ? 0 : gaps.reduce((sum, gap) => sum + Math.max(0, gap - maxGapPeriods), 0);
    const maxGapContribution = maxGapPeriods == null ? 0 : -excessGapPeriods * 8;
    const score = 100 + shiftContribution + saturdayContribution + compactContribution + gapContribution + maxGapContribution;
    const explanation = [
      `Ca ưu tiên ${shift === "any" ? "không đặt" : shift === "morning" ? "buổi sáng" : shift === "afternoon" ? "buổi chiều" : "buổi tối"}: ${preferredMeetings}/${meetings.length} buổi phù hợp.`,
      `${activeDays.size} ngày học${avoidSaturday ? (saturdayCount ? `, ${saturdayCount} buổi Thứ 7` : ", không học Thứ 7") : ""}.`,
      `${gapPeriods} tiết trống${maxGapPeriods == null ? "" : `, ${excessGapPeriods} tiết vượt giới hạn ${maxGapPeriods}`}.`
    ].join(" ");
    return { score, gaps, activeDays: activeDays.size, evaluations: [
      { criterionCode: "SHIFT", criterionName: "Ca học ưu tiên", scoreValue: shiftContribution, weightValue: "1", explanation: `Cộng 12 điểm/buổi đúng ca và trừ 8 điểm/buổi lệch ca; ${preferredMeetings}/${meetings.length} buổi phù hợp.` },
      { criterionCode: "SATURDAY", criterionName: "Tránh học Thứ 7", scoreValue: -saturdayCount, weightValue: avoidSaturday ? "15" : "0", explanation: `${saturdayCount} buổi Thứ 7.` },
      { criterionCode: "COMPACT", criterionName: "Gom lịch học", scoreValue: Math.min(2, freeDays), weightValue: compactDays ? "5" : "0", explanation: `${freeDays} ngày trống, tối đa 2 ngày được cộng điểm.` },
      { criterionCode: "GAPS", criterionName: "Khoảng trống giữa ca", scoreValue: -gapPeriods, weightValue: $("tgNoGap").checked ? "4" : "0", explanation: `${gapPeriods} tiết trống giữa các buổi.` },
      { criterionCode: "MAX_GAP", criterionName: "Vượt số tiết trống tối đa", scoreValue: -excessGapPeriods, weightValue: maxGapPeriods == null ? "0" : "8", explanation: `${excessGapPeriods} tiết vượt giới hạn.` }
    ], explanation };
  }

  function createManualOption(sections, rank = null) {
    const scoring = manualScheduleScore(sections);
    const optionId = -(Date.now() * 1000 + ++manualOptionSequence);
    const optionSections = sections.map((section, sectionIndex) => ({
      sectionId: section.localSectionId || `${section.courseId}-${section.sectionCode}`,
      courseId: section.courseId, courseCode: section.courseCode, courseName: section.courseName,
      credits: Number(section.credits), sectionCode: section.sectionCode, className: section.className,
      instructorName: section.instructorName, roomName: section.roomName, campusName: section.campusName,
      meetings: section.meetings.map((meeting, meetingIndex) => ({
        ...meeting, meetingId: `${optionId}-${sectionIndex}-${meetingIndex}`, weekday: Number(meeting.weekday),
        startTime: meeting.startTime || periodToTime(meeting.startPeriod), endTime: meeting.endTime || periodToTime(meeting.endPeriod, true),
        courseId: section.courseId, courseCode: section.courseCode, courseName: section.courseName,
        sectionId: section.localSectionId || `${section.courseId}-${section.sectionCode}`, sectionCode: section.sectionCode, className: section.className,
        instructorName: section.instructorName, roomName: meeting.roomName || meeting.roomCode || section.roomName, campusName: meeting.campusName || section.campusName
      }))
    }));
    return {
      optionId, optionName: rank ? `Phương án #${rank}` : "Phương án nhập tay đã lưu", optionRank: rank,
      totalCredits: sections.reduce((sum, section) => sum + Number(section.credits || 0), 0),
      totalScore: scoring.score, feasible: true, manual: true, sections: optionSections,
      evaluations: scoring.evaluations, warnings: [], explanation: scoring.explanation
    };
  }

  function manualWeeklySchedule(option) {
    return {
      optionId: option.optionId, optionName: option.optionName, optionRank: option.optionRank,
      totalCredits: option.totalCredits, totalScore: option.totalScore,
      meetings: (option.sections || []).flatMap(section => section.meetings || [])
    };
  }

  function enumerateManualOptions(chosenCourses) {
    if (!chosenCourses.length) throw new Error("Không còn học phần đủ điều kiện để xếp lịch.");
    const groups = chosenCourses.map(course => (course.sections || []).map(section => ({
      ...section, courseId: course.localId, courseCode: course.courseCode, courseName: course.courseName, credits: course.credits,
      localSectionId: `${course.localId}:${section.sectionCode}`
    })));
    if (groups.some(group => !group.length)) throw new Error("Mỗi học phần cần ít nhất một lớp học phần.");
    const minCredits = Number($("minCr").value), maxCredits = Number($("maxCr").value);
    if (!Number.isFinite(minCredits) || !Number.isFinite(maxCredits) || minCredits < Number($("minCr").min) || maxCredits > Number($("maxCr").max) || minCredits > maxCredits) throw new Error("Nhập khoảng tín chỉ hợp lệ.");
    if (groups.some(group => group.some(s => !s.meetings?.length))) throw new Error("Có lớp chưa có lịch học. Hãy bỏ lớp đó trước khi tạo lịch.");
    const all = [];
    function build(index, chosen) {
      if (all.length >= 10000) return;
      if (index === groups.length) { all.push([...chosen]); return; }
      for (const section of groups[index]) {
        chosen.push(section);
        build(index + 1, chosen);
        chosen.pop();
        if (all.length >= 10000) break;
      }
    }
    build(0, []);
    let conflictRejected = 0, creditRejected = 0;
    const valid = [];
    const conflictExamples = [];
    for (const combo of all) {
      const overlaps = manualCombinationConflicts(combo);
      const credits = combo.reduce((sum, section) => sum + Number(section.credits || 0), 0);
      const hasCreditIssue = credits < minCredits || credits > maxCredits;
      if (overlaps.length) { conflictRejected++; if (conflictExamples.length < 3) conflictExamples.push(...overlaps.slice(0, 1)); }
      if (hasCreditIssue) creditRejected++;
      if (overlaps.length || hasCreditIssue) continue;
      valid.push({ sections: combo, credits, score: manualScheduleScore(combo).score });
    }
    $("scheduleCheckDetails").innerHTML = `<b>PB26 · Trùng lịch:</b> ${all.length - conflictRejected}/${all.length} tổ hợp không trùng.`
      + (conflictExamples.length ? `<ul>${conflictExamples.map(line => `<li>${esc(line)}</li>`).join("")}</ul>` : " Không phát hiện xung đột.")
      + `<b>PB28 · Giới hạn tín chỉ:</b> ${all.length - creditRejected}/${all.length} tổ hợp đạt ${minCredits}–${maxCredits} tín chỉ.`
      + `<b>Điều kiện tiên quyết:</b> ${chosenCourses.filter(c => c.id != null).length} môn đã kiểm tra · ${chosenCourses.filter(c => c.id == null).length} môn ngoài danh mục.`;
    if (!valid.length) throw new Error("Không tìm thấy tổ hợp hợp lệ. Kiểm tra lớp bị trùng và khoảng tín chỉ.");
    valid.sort((a, b) => b.score - a.score);
    return { totalCandidates: all.length, conflictRejected, creditRejected, feasibleCandidates: valid.length, valid: valid.slice(0, MAX_OPTIONS) };
  }

  async function createManualSchedule(button) {
    if (scheduleBusy) return;
    scheduleBusy = true;
    setBusy(button, true, "Đang kiểm tra lớp và xếp lịch...");
    try {
      const chosen = selectedCourses();
      const check = await refreshPrerequisiteCheck();
      if (chosen.some(c => c.id != null) && !check) throw new Error(prerequisiteCheckError || "Hãy kiểm tra lại các môn đã chọn.");
      const blocked = new Set((check?.ineligibleCourses || []).map(c => Number(c.courseId)));
      const eligible = chosen.filter(c => !blocked.has(Number(c.id)));
      const result = enumerateManualOptions(eligible);
      options = result.valid.map((combo, index) => createManualOption(combo.sections, index + 1));
      activeOptionId = options.length ? options[0].optionId : null;
      if (!options.length) throw new Error("Không tìm thấy thời khóa biểu hợp lệ.");
      weeklySchedule = manualWeeklySchedule(options[0]);
      scheduleRange = null;
      activeScheduleSemesterId = null;
      $("optHeadSummary").textContent = `${result.totalCandidates} tổ hợp · ${result.conflictRejected} có xung đột · ${result.creditRejected} sai giới hạn tín chỉ · ${result.feasibleCandidates} hợp lệ · Hiển thị ${options.length} phương án`;
      setStatus("Đã tạo phương án từ các lớp đã chọn", `${result.totalCandidates} tổ hợp đã xét · ${result.conflictRejected} tổ hợp trùng giờ · ${result.creditRejected} tổ hợp không đạt tín chỉ.`, false);
      weekIndex = 0;
      setStep(3);
      updateWeekLabel();
      toast(blocked.size ? `Đã loại ${blocked.size} môn chưa đủ điều kiện khỏi các phương án.` : "Đã kiểm tra trùng giờ, giới hạn tín chỉ và xếp hạng phương án.");
    } catch (error) {
      setStatus("Không thể tạo thời khóa biểu", error.message, true);
      toast(error.message);
    } finally {
      scheduleBusy = false;
      setBusy(button, false);
    }
  }

  async function savePreferences() {
    const minCredits = Number($("minCr").value);
    const maxCredits = Number($("maxCr").value);
    if (!Number.isFinite(minCredits) || !Number.isFinite(maxCredits) || minCredits < Number($("minCr").min) || maxCredits > Number($("maxCr").max) || minCredits > maxCredits) {
      throw new Error("Nhập khoảng tín chỉ hợp lệ; số tối thiểu không được lớn hơn số tối đa.");
    }
    await api(`/api/registration/plans/${planId}/credit-limits`, {
      method: "PUT", body: JSON.stringify({ minCredits, maxCredits })
    });
    const shift = document.querySelector("#shiftSeg button.active")?.dataset.sh || "any";
    const maxGapValue = $("maxGapPeriods").value;
    await api(`/api/registration/plans/${planId}/schedule-preferences`, {
      method: "PUT",
      body: JSON.stringify({
        preferredShift: shift === "any" ? "ANY" : shift.toUpperCase(),
        avoidSaturday: $("tgNoSat").checked,
        compactDays: $("tgCompact").checked,
        minimizeGaps: $("tgNoGap").checked,
        preferredFreeDays: [],
        maxGapPeriods: maxGapValue === "" ? null : Number(maxGapValue)
      })
    });
  }

  async function createSchedule(button) {
    if (needsLocalSchedule()) return createManualSchedule(button);
    if (scheduleBusy) return;
    scheduleBusy = true;
    setBusy(button, true, "Đang kiểm tra và xếp lịch...");
    try {
      await syncPlan();
      await savePreferences();
      const requestedIds = catalogIds();
      prerequisiteCheck = await api("/api/registration/checks/prerequisites", {
        method: "POST", body: JSON.stringify({ planId, courseIds: requestedIds })
      });
      prerequisiteCheckError = "";
      renderDoneCourses();
      const ineligibleIds = new Set((prerequisiteCheck.ineligibleCourses || []).map(course => Number(course.courseId)));
      const eligibleCourseIds = requestedIds.filter(courseId => !ineligibleIds.has(Number(courseId)));
      if (!eligibleCourseIds.length) throw new Error("Không còn học phần đủ điều kiện để tạo thời khóa biểu.");
      const eligibleCredits = selectedCourses()
        .filter(course => !ineligibleIds.has(Number(course.courseId ?? course.id)))
        .reduce((sum, course) => sum + Number(course.credits), 0);
      if (eligibleCredits < Number($("minCr").value) || eligibleCredits > Number($("maxCr").value)) {
        throw new Error(`Có ${eligibleCredits} tín chỉ đủ điều kiện. Hãy chọn học phần trong khoảng ${$("minCr").value}–${$("maxCr").value} tín chỉ.`);
      }
      if (eligibleCourseIds.length !== requestedIds.length) {
        await api(`/api/registration/plans/${planId}/courses`, {
          method: "PUT", body: JSON.stringify({ courseIds: eligibleCourseIds })
        });
        toast(`Loại ${ineligibleIds.size} học phần chưa đủ điều kiện khỏi lần tạo lịch này; danh sách đã chọn được giữ nguyên.`);
      }

      const combinations = enumerateCombinations(eligibleCourseIds);
      if (!combinations.length) throw new Error("Không tìm thấy tổ hợp lớp học phần để kiểm tra.");
      setStatus("Đang kiểm tra điều kiện bắt buộc...", `Đang kiểm tra ${combinations.length} tổ hợp lớp học phần từ Backend.`);
      const [conflicts, credits] = await Promise.all([
        api("/api/registration/checks/schedule-conflicts", {
          method: "POST", body: JSON.stringify({ planId, combinations })
        }),
        api("/api/registration/checks/credit-limits", {
          method: "POST", body: JSON.stringify({ planId, combinations })
        })
      ]);
      setStatus("Đang xếp hạng phương án...",
        `Trùng lịch: ${conflicts.validCount}/${conflicts.totalChecked} hợp lệ · Tín chỉ: ${credits.validCount}/${credits.totalChecked} đạt giới hạn.`);
      const conflictExamples = (conflicts.rejectedCombinations || []).flatMap(combo => (combo.conflicts || []).map(item =>
        `${item.sectionACode || "Lớp A"} và ${item.sectionBCode || "Lớp B"} trùng thứ ${item.weekday}, ${item.sectionAPeriods || ""} với ${item.sectionBPeriods || ""}`));
      const creditExamples = (credits.rejectedCombinations || []).slice(0, 3).map(item => item.reason || `Tổ hợp ${item.combinationIndex}: ${item.totalCredits} tín chỉ không nằm trong giới hạn.`);
      $("scheduleCheckDetails").innerHTML = `<b>PB26 · Trùng lịch:</b> ${conflicts.validCount}/${conflicts.totalChecked} tổ hợp hợp lệ.`
        + (conflictExamples.length ? `<ul>${conflictExamples.slice(0, 3).map(line => `<li>${esc(line)}</li>`).join("")}</ul>` : " Không phát hiện xung đột.")
        + `<b>PB28 · Giới hạn tín chỉ:</b> ${credits.validCount}/${credits.totalChecked} tổ hợp đạt.`
        + (creditExamples.length ? `<ul>${creditExamples.map(line => `<li>${esc(line)}</li>`).join("")}</ul>` : " Tất cả tổ hợp đạt giới hạn.");
      const selectedSectionIds = selectedCourses()
        .filter(c => eligibleCourseIds.includes(c.id))
        .flatMap(c => c.sections.map(s => s.id));
      const generated = await api("/api/schedules/generate", {
        method: "POST", body: JSON.stringify({ registrationPlanId: planId, maxOptions: MAX_OPTIONS, selectedSectionIds })
      });
      options = Array.isArray(generated.options) ? generated.options.slice(0, MAX_OPTIONS) : [];
      activeOptionId = options.length ? options[0].optionId : null;
      if (!options.length) {
        setStatus("Không có phương án hợp lệ", `Đã xét ${generated.totalCandidates} tổ hợp; không có tổ hợp nào cùng thỏa thời khóa biểu, điều kiện và giới hạn tín chỉ.`, true);
        throw new Error("Không tìm thấy thời khóa biểu đáp ứng các điều kiện bắt buộc.");
      }
      setStatus("Đã tạo phương án thời khóa biểu",
        `${generated.totalCandidates} tổ hợp đã xét · ${generated.feasibleCandidates} tổ hợp hợp lệ · ${options.length} phương án được xếp hạng.`);
      $("optHeadSummary").textContent = `${generated.totalCandidates} tổ hợp · ${generated.totalCandidates - generated.feasibleCandidates} bị loại · ${generated.feasibleCandidates} hợp lệ · Hiển thị ${options.length} phương án`;
      weekIndex = 0;
      setStep(3);
      await loadWeekly(activeOptionId);
      toast("Đã tạo và xếp hạng phương án từ dữ liệu Backend.");
    } catch (error) {
      if (!$("scheduleStatusTitle").textContent.startsWith("Không có phương án")) setStatus("Không thể tạo thời khóa biểu", error.message, true);
      toast(error.message);
    } finally {
      scheduleBusy = false;
      setBusy(button, false);
    }
  }

  function activeOption() {
    return options.find(option => String(option.optionId) === String(activeOptionId)) || null;
  }

  async function loadWeekly(optionId) {
    if (!optionId) return;
    const option = options.find(item => String(item.optionId) === String(optionId));
    if (option && option.manual) {
      weeklySchedule = manualWeeklySchedule(option);
      scheduleRange = null;
      activeScheduleSemesterId = null;
      renderOptions();
      renderTimetable();
      updateWeekLabel();
      return;
    }
    try {
      weeklySchedule = await api(`/api/schedules/options/${optionId}/weekly`);
      activeScheduleSemesterId = weeklySchedule.semesterId || semester?.id || null;
      scheduleRange = {
        startDate: weeklySchedule.semesterStartDate || semester?.startDate,
        endDate: weeklySchedule.semesterEndDate || semester?.endDate
      };
      renderOptions();
      renderTimetable();
      updateWeekLabel();
    } catch (error) {
      weeklySchedule = null;
      renderTimetable();
      toast(error.message);
    }
  }

  function renderOptions() {
    const summary = $("optHeadSummary");
    if (summary && !summary.textContent) summary.textContent = `${options.length} phương án hợp lệ`;
    $("optList").innerHTML = options.length ? options.map(option => {
      const selected = Number(option.optionId) === Number(activeOptionId);
      const daysCount = new Set((option.sections || []).flatMap(section => (section.meetings || []).map(meeting => meeting.weekday))).size;
      const warnings = (option.warnings || []).length;
      const checks = option.manual
        ? `<span>Không trùng lịch</span><span>Đạt giới hạn tín chỉ</span><span>Lớp tự chọn</span>`
        : `<span>Đã kiểm tra xung đột</span><span>Đủ điều kiện</span>`;
      return `<div class="opt-card ${selected ? "active" : ""}" data-oid="${option.optionId}">
        <div class="opt-top"><span class="opt-badge">${option.optionRank ? `#${option.optionRank}` : "✎"}</span>
        <div class="opt-title"><b>${esc(option.optionName)}</b><small>${esc(option.totalCredits)} tín chỉ · ${daysCount} ngày học</small></div>
        <div class="opt-score"><b>${esc(option.totalScore)}</b><small>điểm</small></div></div>
        <div class="opt-tags">${checks}${warnings ? `<span>${warnings} cảnh báo</span>` : ""}</div>
        <button class="opt-save-action" type="button" data-save-option="${esc(option.optionId)}" ${!option.manual && savedOptionIds.has(Number(option.optionId)) ? "disabled" : ""}>${!option.manual && savedOptionIds.has(Number(option.optionId)) ? "✓ Đã lưu vào thư viện" : "Lưu phương án này"}</button>
      </div>`;
    }).join("") : `<div class="empty-state">Chưa có phương án thời khóa biểu. Chọn học phần, lưu tiêu chí và tạo lịch.</div>`;
    const option = activeOption();
    if (option) {
      const sectionCount = (option.sections || []).length;
      $("ttOptTitle").textContent = option.optionRank ? `Phương án #${option.optionRank}` : option.optionName;
      $("ttBestPill").style.display = option.optionRank === 1 ? "inline-block" : "none";
      const freeDays = Math.max(0, 7 - new Set((option.sections || []).flatMap(section => (section.meetings || []).map(meeting => meeting.weekday))).size);
      $("ttSub").textContent = `${option.totalCredits} tín chỉ · ${sectionCount} học phần · ${freeDays} ngày trống`;
      $("aiWhyDesc").textContent = (option.evaluations || []).filter(item => Number(item.weightValue) !== 0)
        .map(item => `${item.criterionName}: ${item.explanation}`).join(" ") || "Điểm được tính theo các tiêu chí đã lưu.";
    }
  }

  function periodTime(period, useEnd = false) {
    const meeting = (weeklySchedule?.meetings || []).find(item => useEnd
      ? Number(item.endPeriod) === Number(period) && item.endTime
      : Number(item.startPeriod) === Number(period) && item.startTime);
    return meeting ? String(useEnd ? meeting.endTime : meeting.startTime).slice(0, 5) : "";
  }

  function renderTimetable() {
    const meetings = weeklySchedule && Array.isArray(weeklySchedule.meetings) ? weeklySchedule.meetings : [];
    if (!meetings.length) {
      $("ttBody").innerHTML = `<tr><td colspan="8"><div class="empty-state">Chưa có dữ liệu lịch học từ Backend.</div></td></tr>`;
      return;
    }
    const byDay = new Map();
    meetings.forEach(meeting => {
      const day = Number(meeting.weekday);
      if (!byDay.has(day)) byDay.set(day, []);
      byDay.get(day).push(meeting);
    });
    const occupied = new Set();
    const rows = [];
    for (let period = 1; period <= 12; period++) {
      const displayTime = periodTime(period);
      let row = `<tr><td><div class="slot-t">${displayTime || `Tiết ${period}`}</div><div class="slot-p">Tiết ${period}</div></td>`;
      for (let day = 1; day <= 7; day++) {
        const key = `${day}-${period}`;
        if (occupied.has(key)) continue;
        const meeting = (byDay.get(day) || []).find(item => Number(item.startPeriod) === period);
        if (!meeting) { row += "<td></td>"; continue; }
        const span = Math.max(1, Math.min(12 - period + 1, Number(meeting.endPeriod) - period + 1));
        for (let covered = period + 1; covered < period + span; covered++) occupied.add(`${day}-${covered}`);
        const course = esc(meeting.courseName);
        const courseCode = esc(meeting.courseCode);
        const timeText = [meeting.startTime, meeting.endTime].filter(Boolean).map(time => String(time).slice(0, 5)).join("–");
        row += `<td rowspan="${span}"><div class="ev-card ${colorFor(meeting.courseId)}">
          <div class="ev-top"><b title="${course}">${course}</b></div>
          <small>${courseCode} · ${esc(meeting.sectionCode)}${meeting.className ? ` · ${esc(meeting.className)}` : ""}</small>
          <small>${esc(meeting.roomName || "Chưa xếp phòng")}${meeting.campusName ? ` · ${esc(meeting.campusName)}` : ""}</small>
          <small>${timeText || `Tiết ${meeting.startPeriod}–${meeting.endPeriod}`} · ${esc(meeting.instructorName || "Chưa phân công")}</small>
          ${activeOption()?.manual ? "" : `<button type="button" data-edit-section="${meeting.sectionId}" data-course="${meeting.courseId}">Đổi lớp</button>`}
        </div></td>`;
      }
      row += "</tr>";
      rows.push(row);
    }
    $("ttBody").innerHTML = rows.join("");
    $("ttBody").closest("table").querySelectorAll("thead th").forEach((header, index) => {
      if (index) header.textContent = days[index - 1];
    });
  }

  function updateWeekLabel() {
    if (!scheduleRange || !scheduleRange.startDate || !scheduleRange.endDate) {
      $("weekLabel").textContent = `Tuần ${weekIndex + 1} · Lịch lặp hàng tuần`;
      return;
    }
    const start = new Date(`${scheduleRange.startDate}T00:00:00`);
    const end = new Date(start);
    end.setDate(end.getDate() + 6);
    const semesterEnd = new Date(`${scheduleRange.endDate}T00:00:00`);
    if (end > semesterEnd) end.setTime(semesterEnd.getTime());
    const fmt = date => `${String(date.getDate()).padStart(2, "0")}/${String(date.getMonth() + 1).padStart(2, "0")}`;
    $("weekLabel").textContent = `Tuần ${weekIndex + 1} · ${fmt(start)}–${fmt(end)}`;
    $("prevWeek").disabled = weekIndex <= 0;
    $("nextWeek").disabled = end >= semesterEnd;
  }

  function openOverlay(id) {
    $(id).classList.add("open");
    document.body.classList.add("modal-open");
  }
  function closeOverlay(id) {
    $(id).classList.remove("open");
    if (!document.querySelector(".overlay.open")) document.body.classList.remove("modal-open");
  }

  function openSaveModal(option = activeOption()) {
    if (!option) return toast("Hãy chọn một phương án thời khóa biểu trước.");
    activeOptionId = option.optionId;
    renderOptions();
    const shift = document.querySelector("#shiftSeg button.active")?.textContent.trim() || "thời khóa biểu";
    $("planAliasInput").value = `${option.manual ? option.optionName : `Lịch ${shift}`} · ${semester ? semester.semesterCode : "SmartEdu"}`;
    openOverlay("saveTtOverlay");
  }

  async function saveSchedule() {
    const option = activeOption();
    const displayName = $("planAliasInput").value.trim();
    if (!option || !displayName) return toast("Chọn phương án và nhập tên gợi nhớ.");
    try {
      const request = option.manual
        ? {
            displayName,
            snapshot: {
              version: 1,
              semesterName: semester ? semesterLabel(semester) : "Lịch nhập tay",
              option,
              weeklySchedule: manualWeeklySchedule(option)
            }
          }
        : { optionId: option.optionId, displayName };
      await api("/api/schedules/saved", {
        method: "POST", body: JSON.stringify(request)
      });
      if (!option.manual) savedOptionIds.add(Number(option.optionId));
      renderOptions();
      closeOverlay("saveTtOverlay");
      toast("Đã lưu phương án vào tài khoản của bạn.");
      if (location.hash === "#saved-schedules") await refreshSavedSchedules();
    } catch (error) { toast(error.message); }
  }

  async function showSavedSchedules() {
    const navButton = document.querySelector('#nav button[data-page="saved-schedules"]');
    if (navButton) navButton.click();
    else await refreshSavedSchedules();
  }

  async function refreshSavedSchedules() {
    $("savedSchedulesList").innerHTML = `<div class="empty-state">Đang tải lịch đã lưu...</div>`;
    $("savedSchedulesList").hidden = false;
    $("savedScheduleDetail").hidden = true;
    activeSavedScheduleId = null;
    try {
      const remote = await api("/api/schedules/saved");
      savedSchedules = Array.isArray(remote) ? remote : [];
      savedOptionIds.clear();
      savedSchedules.filter(item => !item.manual && item.optionId != null)
        .forEach(item => savedOptionIds.add(Number(item.optionId)));
      renderSavedSchedules();
      renderOptions();
    } catch (error) {
      $("savedSchedulesList").innerHTML = `<div class="empty-state">${esc(error.message)}</div>`;
    }
  }

  function renderSavedSchedules() {
    $("savedSchedulesList").innerHTML = savedSchedules.length ? savedSchedules.map(saved => `
      <article class="saved-schedule-card" data-saved-id="${esc(saved.id)}">
        <div class="saved-card-title">
          <span class="saved-card-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="16" rx="2"/><path d="M16 3v4M8 3v4M3 10h18M8 14h3M8 17h7"/></svg></span>
          <div><h3>${esc(saved.displayName)}</h3><p>${esc(saved.semesterName || "Chưa có thông tin học kỳ")}</p></div>
        </div>
        <div class="saved-card-meta">
          <span>Ngày lưu<b>${saved.savedAt ? new Date(saved.savedAt).toLocaleDateString("vi-VN") : "—"}</b></span>
          <span>Số học phần<b>${esc(saved.courseCount ?? 0)}</b></span>
          <span>Tổng tín chỉ<b>${esc(saved.totalCredits ?? 0)}</b></span>
          <span>Nguồn<b>${saved.manual ? "Lịch tự chọn" : "Phương án đề xuất"}</b></span>
        </div>
        <div class="saved-card-actions">
          <button type="button" data-action="view">Xem lịch tuần</button>
          <button type="button" data-action="rename">Đổi tên</button>
          <button type="button" data-action="delete">Xóa</button>
        </div>
      </article>`).join("") : `<div class="empty-state" style="grid-column:1/-1;padding:50px 20px"><b>Bạn chưa lưu thời khóa biểu nào</b><p style="margin-top:8px">Tạo một phương án mới để bắt đầu thư viện lịch cá nhân.</p></div>`;
  }

  async function handleSavedAction(event) {
    const button = event.target.closest("button[data-action]");
    const row = event.target.closest("[data-saved-id]");
    if (!button || !row) return;
    const saved = savedSchedules.find(item => String(item.id) === String(row.dataset.savedId));
    if (!saved) return;
    try {
      if (button.dataset.action === "view") {
        await openSavedScheduleDetail(saved);
      } else if (button.dataset.action === "rename") {
        const name = window.prompt("Tên gợi nhớ mới:", saved.displayName);
        if (name == null) return;
        if (!name.trim()) return toast("Tên thời khóa biểu không được để trống.");
        const updated = await api(`/api/schedules/saved/${saved.id}`, { method: "PUT", body: JSON.stringify({ displayName: name.trim() }) });
        savedSchedules = savedSchedules.map(item => String(item.id) === String(saved.id) ? updated : item);
        renderSavedSchedules();
        if (String(activeSavedScheduleId) === String(saved.id)) $("savedDetailTitle").textContent = updated.displayName;
        toast("Đã cập nhật tên phương án.");
      } else if (button.dataset.action === "delete") {
        if (!window.confirm(`Xóa phương án “${saved.displayName}”?`)) return;
        await api(`/api/schedules/saved/${saved.id}`, { method: "DELETE" });
        savedSchedules = savedSchedules.filter(item => String(item.id) !== String(saved.id));
        if (saved.optionId != null) savedOptionIds.delete(Number(saved.optionId));
        renderSavedSchedules();
        if (String(activeSavedScheduleId) === String(saved.id)) {
          $("savedScheduleDetail").hidden = true;
          $("savedSchedulesList").hidden = false;
          activeSavedScheduleId = null;
        }
        renderOptions();
        toast("Đã xóa phương án đã lưu.");
      }
    } catch (error) { toast(error.message); }
  }

  async function openSavedScheduleDetail(saved) {
    const detail = await api(`/api/schedules/saved/${saved.id}`);
    const weekly = detail.manual ? detail.snapshot.weeklySchedule : detail.weeklySchedule;
    if (!weekly || !Array.isArray(weekly.meetings)) throw new Error("Không tải được lịch tuần của phương án đã lưu.");
    activeSavedScheduleId = saved.id;
    $("savedDetailTitle").textContent = detail.displayName;
    $("savedDetailMeta").textContent = `${detail.semesterName || "Lịch nhập tay"} · ${detail.courseCount} học phần · ${detail.totalCredits} tín chỉ · Lưu ngày ${detail.savedAt ? new Date(detail.savedAt).toLocaleDateString("vi-VN") : "—"}`;
    $("savedWeekLabel").textContent = weekly.semesterStartDate && weekly.semesterEndDate
      ? `${weekly.semesterStartDate} – ${weekly.semesterEndDate} · Lịch lặp hàng tuần`
      : "Lịch lặp theo tuần";
    renderSavedWeek(weekly.meetings);
    $("savedSchedulesList").hidden = true;
    $("savedScheduleDetail").hidden = false;
    $("savedScheduleDetail").scrollIntoView({ behavior: "smooth", block: "start" });
  }

  function renderSavedWeek(meetings) {
    const byDay = new Map();
    meetings.forEach(meeting => {
      const day = Number(meeting.weekday);
      if (!byDay.has(day)) byDay.set(day, []);
      byDay.get(day).push(meeting);
    });
    const occupied = new Set();
    const rows = [];
    for (let period = 1; period <= 12; period++) {
      const rowMeetings = meetings.filter(meeting => Number(meeting.startPeriod) === period);
      const startTime = rowMeetings.find(meeting => meeting.startTime)?.startTime;
      let row = `<tr><td><div class="slot-t">${startTime ? esc(String(startTime).slice(0, 5)) : `Tiết ${period}`}</div><div class="slot-p">Tiết ${period}</div></td>`;
      for (let day = 1; day <= 7; day++) {
        const key = `${day}-${period}`;
        if (occupied.has(key)) continue;
        const meeting = (byDay.get(day) || []).find(item => Number(item.startPeriod) === period);
        if (!meeting) { row += "<td></td>"; continue; }
        const span = Math.max(1, Math.min(12 - period + 1, Number(meeting.endPeriod) - period + 1));
        for (let covered = period + 1; covered < period + span; covered++) occupied.add(`${day}-${covered}`);
        const courseName = esc(meeting.courseName || meeting.courseCode || "Học phần");
        const timeText = [meeting.startTime, meeting.endTime].filter(Boolean).map(time => String(time).slice(0, 5)).join("–");
        row += `<td rowspan="${span}"><div class="ev-card ${colorFor(meeting.courseId)}"><div class="ev-top"><b title="${courseName}">${courseName}</b></div>
          <small>${esc(meeting.courseCode || "")} · ${esc(meeting.sectionCode || "")}${meeting.className ? ` · ${esc(meeting.className)}` : ""}</small>
          <small>${esc(meeting.roomName || "Chưa xếp phòng")}${meeting.campusName ? ` · ${esc(meeting.campusName)}` : ""}</small>
          <small>${timeText || `Tiết ${meeting.startPeriod}–${meeting.endPeriod}`} · ${esc(meeting.instructorName || "Chưa phân công")}</small></div></td>`;
      }
      row += "</tr>";
      rows.push(row);
    }
    $("savedTtBody").innerHTML = rows.join("");
  }

  function openCompare() {
    selectedForCompare = new Set(activeOptionId ? [Number(activeOptionId)] : []);
    renderCompare();
    openOverlay("compareOverlay");
  }

  function renderCompare(result = null) {
    const resultMap = result ? new Map(result.map(option => [Number(option.optionId), option])) : null;
    $("cmpGrid").innerHTML = options.map(option => {
      const checked = selectedForCompare.has(Number(option.optionId));
      const detail = resultMap && resultMap.get(Number(option.optionId)) || option;
      const daysCount = new Set((detail.sections || []).flatMap(section => (section.meetings || []).map(meeting => meeting.weekday))).size;
      const gaps = (detail.evaluations || []).find(item => item.criterionCode === "GAPS");
      const sectionSummary = (detail.sections || []).map(section => {
        const meetingSummary = (section.meetings || []).map(meeting => `T${meeting.weekday} ${meeting.startPeriod}–${meeting.endPeriod}`).join(", ");
        return `${section.courseCode}: ${section.sectionCode}${section.className ? ` · ${section.className}` : ""}${meetingSummary ? ` (${meetingSummary})` : ""}`;
      }).join(" · ");
      return `<div class="cmp-col ${option.optionRank === 1 ? "rec" : ""}">
        ${option.optionRank === 1 ? '<span class="cmp-rec-tag">ĐIỂM CAO NHẤT</span>' : ""}
        <h4>${esc(option.optionName)}</h4><div class="cmp-score"><b>${esc(option.totalScore)}</b><span>điểm</span></div>
        <label class="cmp-check"><input type="checkbox" data-compare="${option.optionId}" ${checked ? "checked" : ""}> So sánh phương án này</label>
        <div class="cmp-rows"><div>${esc(option.totalCredits)} tín chỉ</div><div>${daysCount} ngày học / tuần</div>
          <div>${(detail.sections || []).length} lớp học phần</div>
          <div style="max-height:130px;overflow:auto;line-height:1.5">${esc(sectionSummary || "Chưa có thông tin lớp")}</div>
          <div>${gaps ? `Điểm khoảng trống: ${esc(gaps.scoreValue)} × ${esc(gaps.weightValue)}` : "Chưa có giải thích khoảng trống"}</div>
        </div><button type="button" class="btn-pick-opt" data-pick="${option.optionId}">Xem phương án</button>
      </div>`;
    }).join("");
    $("cmpGrid").insertAdjacentHTML("beforeend", `<div style="grid-column:1/-1;display:flex;justify-content:flex-end;gap:10px"><button type="button" class="btn-submit" id="runCompare">So sánh đã chọn</button></div>`);
  }

  async function compareSelected() {
    const ids = [...selectedForCompare];
    if (ids.length < 2 || ids.length > 3) return toast("Chọn từ 2 đến 3 phương án để so sánh.");
    const selectedOptions = options.filter(option => ids.includes(Number(option.optionId)));
    if (selectedOptions.some(option => option.manual) && selectedOptions.some(option => !option.manual)) return toast("Hãy so sánh các phương án cùng một nguồn dữ liệu.");
    if (selectedOptions.every(option => option.manual)) {
      renderCompare(selectedOptions);
      return toast("Đã so sánh các phương án tự chọn.");
    }
    try {
      const result = await api("/api/schedules/compare", { method: "POST", body: JSON.stringify({ optionIds: ids }) });
      renderCompare(result.options || []);
      toast("Đã tải dữ liệu so sánh từ Backend.");
    } catch (error) { toast(error.message); }
  }

  function openEvaluation() {
    const option = activeOption();
    if (!option) return;
    const items = option.evaluations || [];
    const rows = items.map(item => `
      <div class="done-item"><b>${esc(item.criterionName)}</b><span class="code">${esc(item.scoreValue)} × ${esc(item.weightValue)} điểm</span><small>${esc(item.explanation)}</small></div>
    `).join("");
    const warningRows = (option.warnings || []).map(warning => `<div class="tg-row"><div class="tg-info"><b>${esc(warning.warningType)} · ${esc(warning.severity)}</b><small>${esc(warning.warningMessage)}</small></div></div>`).join("");
    $("evalContent").innerHTML = `<div class="done-item"><b>Tổng điểm</b><span class="grade">${esc(option.totalScore)}</span><span class="code">${option.optionRank ? `Hạng ${option.optionRank}` : "Phương án đã sửa"}</span></div>${rows || '<div class="empty-state">Backend chưa trả về chi tiết điểm cho phương án này.</div>'}${warningRows ? `<h3 style="margin-top:16px">Cảnh báo</h3>${warningRows}` : ""}`;
    openOverlay("evalOverlay");
  }

  async function openEditSection(sectionId, courseId) {
    const option = activeOption();
    if (!option) return;
    const item = (option.sections || []).find(section => Number(section.sectionId) === Number(sectionId));
    if (!item) return;
    editingSection = item;
    $("editSectionCourse").textContent = `${item.courseCode} · ${item.courseName} · lớp hiện tại ${item.sectionCode}`;
    let sectionCatalog = catalogSections;
    if (activeScheduleSemesterId && Number(activeScheduleSemesterId) !== Number(semester?.id)) {
      sectionCatalog = await api(`/api/academic/semesters/${activeScheduleSemesterId}/sections?courseId=${courseId}`);
    }
    const candidates = sectionCatalog.filter(section => Number(section.courseId) === Number(courseId)
      && Number(section.id) !== Number(sectionId) && section.sectionStatus === "OPEN"
      && Number(section.currentEnrollment) < Number(section.maxCapacity));
    $("editSectionSelect").innerHTML = candidates.length ? candidates.map(section => {
      const times = (section.meetings || []).map(meeting => `${days[Number(meeting.weekday) - 1] || `Thứ ${meeting.weekday}`}, tiết ${meeting.startPeriod}–${meeting.endPeriod}`).join(" · ");
      return `<option value="${section.id}">${esc(section.sectionCode)} · ${esc(times || "Chưa có lịch")}</option>`;
    }).join("") : `<option value="">Không có lớp khác còn chỗ</option>`;
    $("confirmEditSection").disabled = !candidates.length;
    openOverlay("editSectionOverlay");
  }

  async function applySectionEdit() {
    const option = activeOption();
    const newSectionId = Number($("editSectionSelect").value);
    if (!option || !editingSection || !newSectionId) return;
    const button = $("confirmEditSection");
    setBusy(button, true, "Đang kiểm tra...");
    try {
      const result = await api(`/api/schedules/options/${option.optionId}/replace-section`, {
        method: "POST",
        body: JSON.stringify({ oldSectionId: editingSection.sectionId, newSectionId, newOptionName: `${option.optionName} (Đã chỉnh sửa)` })
      });
      const compared = await api("/api/schedules/compare", {
        method: "POST", body: JSON.stringify({ optionIds: [option.optionId, result] })
      });
      const edited = compared.options.find(item => Number(item.optionId) === Number(result));
      if (!edited) throw new Error("Không tải được phương án đã chỉnh sửa.");
      options.push(edited);
      activeOptionId = edited.optionId;
      closeOverlay("editSectionOverlay");
      await loadWeekly(activeOptionId);
      toast("Đã kiểm tra xung đột và tạo phiên bản thời khóa biểu đã chỉnh sửa.");
    } catch (error) { toast(error.message); }
    finally { setBusy(button, false); }
  }

  async function uploadTranscript(file) {
    const extension = String(file.name || "").split(".").pop().toLowerCase();
    if (!["csv", "xlsx"].includes(extension)) return toast("Chỉ hỗ trợ bảng điểm CSV hoặc XLSX.");
    const form = new FormData();
    form.append("file", file);
    if (semester) form.append("semesterId", semester.id);
    try {
      const result = await api("/api/registration/academic-records/import", { method: "POST", body: form });
      transcriptImportErrors = result.errors || [];
      const records = await api("/api/registration/academic-records");
      setAcademicRecords(records);
      renderDoneCourses();
      refreshPrerequisiteCheck();
      const errors = transcriptImportErrors.length ? ` ${transcriptImportErrors.length} dòng cần kiểm tra; lỗi được liệt kê bên dưới.` : "";
      toast(`Đã nhập bảng điểm: ${result.validRows || 0} dòng hợp lệ.${errors}`);
    } catch (error) { toast(error.message); }
  }

  $("schCourseSearch").addEventListener("input", renderStep1);
  $("manualCourseSearch").addEventListener("input", renderStep1);
  $("sourceCatalog").addEventListener("click", () => switchScheduleSource("catalog"));
  $("sourceManual").addEventListener("click", () => switchScheduleSource("manual"));
  $("manualCourseCode").addEventListener("change", event => {
    if (manualEditingId) return;
    const code = normalizedCode(event.target.value);
    const course = catalogCourse(code) || manualCourses.find(c => courseKey(c) === code);
    if (course) {
      $("manualCourseName").value = course.courseName;
      $("manualCourseCredits").value = course.credits;
      toast("Đã nhận diện học phần. Chỉ cần điền thông tin lớp mới.");
    }
  });
  $("btnAddManualCourse").addEventListener("click", () => openManualEditor());
  $("btnImportManualCourses").addEventListener("click", () => $("manualCoursesInput").click());
  $("manualCoursesInput").addEventListener("change", event => {
    const file = event.target.files && event.target.files[0];
    if (file) importManualCourses(file);
    event.target.value = "";
  });
  $("manualCourseList").addEventListener("change", changeSelection);
  $("manualCourseList").addEventListener("click", event => {
    const edit = event.target.closest("button[data-edit-manual]");
    const remove = event.target.closest("button[data-delete-manual]");
    if (edit) openManualEditor(edit.dataset.editManual);
    if (remove) removeManualCourse(remove.dataset.deleteManual);
  });
  $("manualSectionList").addEventListener("click", event => {
    const addMeeting = event.target.closest("button[data-add-manual-meeting]");
    const removeSection = event.target.closest("button[data-remove-manual-section]");
    const removeMeeting = event.target.closest("button[data-remove-manual-meeting]");
    if (!manualDraft || !(addMeeting || removeSection || removeMeeting)) return;
    snapshotManualDraft();
    if (addMeeting) manualDraft.sections[Number(addMeeting.dataset.addManualMeeting)].meetings.push(blankManualMeeting());
    else if (removeSection) manualDraft.sections.splice(Number(removeSection.dataset.removeManualSection), 1);
    else if (removeMeeting) {
      const [sectionIndex, meetingIndex] = removeMeeting.dataset.removeManualMeeting.split(":").map(Number);
      manualDraft.sections[sectionIndex].meetings.splice(meetingIndex, 1);
    }
    renderManualEditor();
  });
  $("manualSectionList").addEventListener("input", event => {
    const input = event.target.closest("input[data-meeting-field]");
    if (!input) return;
    const row = input.closest(".manual-meeting-row");
    const startPeriod = row.querySelector('[data-meeting-field="startPeriod"]');
    const endPeriod = row.querySelector('[data-meeting-field="endPeriod"]');
    const startTime = row.querySelector('[data-meeting-field="startTime"]');
    const endTime = row.querySelector('[data-meeting-field="endTime"]');
    if (input === startTime || input === endTime) {
      const derived = periodsFromTimes(startTime.value, endTime.value);
      if (derived) { startPeriod.value = derived.startPeriod; endPeriod.value = derived.endPeriod; }
    } else {
      startTime.value = periodToTime(startPeriod.value);
      endTime.value = periodToTime(endPeriod.value, true);
    }
  });
  $("btnAddManualSection").addEventListener("click", () => {
    snapshotManualDraft();
    manualDraft.sections.push(blankManualSection(manualDraft.sections.length + 1));
    renderManualEditor();
  });
  $("saveManualCourse").addEventListener("click", saveManualCourse);
  $("closeManualCourse").addEventListener("click", closeManualEditor);
  $("cancelManualCourse").addEventListener("click", closeManualEditor);
  $("schCourseList").addEventListener("change", changeSelection);
  $("schCourseList").addEventListener("click", event => {
    const button = event.target.closest("button[data-toggle-course-sections]");
    if (!button) return;
    const courseId = Number(button.dataset.toggleCourseSections);
    if (expandedCatalogCourseIds.has(courseId)) expandedCatalogCourseIds.delete(courseId);
    else expandedCatalogCourseIds.add(courseId);
    renderStep1();
  });
  $("schSelList").addEventListener("click", event => {
    const button = event.target.closest("button[data-remove-course]");
    if (!button) return;
    const {removeCourse: code, removeSection: section} = button.dataset;
    if (section) selectSections({courseCode: code}, [{sectionCode: section}], false);
    else selection.delete(code);
    selectionChanged();
  });
  $("doneCourseList").addEventListener("click", async event => {
    if (event.target.closest("#saveAcademicRecord")) return saveAcademicRecord();
    if (event.target.closest("#cancelAcademicRecordEdit")) {
      editingAcademicRecordId = null;
      return renderDoneCourses();
    }
    const editButton = event.target.closest("button[data-edit-record]");
    if (editButton) {
      editingAcademicRecordId = Number(editButton.dataset.editRecord);
      return renderDoneCourses();
    }
    const deleteButton = event.target.closest("button[data-delete-record]");
    if (!deleteButton) return;
    const record = academicRecords.find(item => Number(item.recordId) === Number(deleteButton.dataset.deleteRecord));
    if (!record || !window.confirm(`Xóa kết quả học phần ${record.courseCode}?`)) return;
    try {
      await api(`/api/registration/academic-records/${record.recordId}`, { method: "DELETE" });
      editingAcademicRecordId = null;
      transcriptImportErrors = [];
      await loadAcademicRecords();
      renderDoneCourses();
      refreshPrerequisiteCheck();
      toast("Đã xóa kết quả học phần.");
    } catch (error) { toast(error.message); }
  });
  $("schTerm").addEventListener("change", event => loadSemesterData(Number(event.target.value)).catch(error => setStatus("Không tải được học kỳ", error.message, true)));
  $("toStep2").addEventListener("click", async () => {
    const button = $("toStep2");
    if (!selection.size) return toast("Vui lòng chọn ít nhất một học phần.");
    setBusy(button, true, "Đang tải hồ sơ và tiêu chí...");
    try {
      if (needsLocalSchedule()) {
        await loadAcademicRecords();
        if (!$("minCr").value) $("minCr").value = "12";
        if (!$("maxCr").value) $("maxCr").value = "25";
        prerequisiteCheck = null;
        prerequisiteCheckError = "";
        updateCreditRange();
        await refreshPrerequisiteCheck();
      } else {
        await loadPlanSettings();
        await refreshPrerequisiteCheck();
      }
      setStep(2);
    }
    catch (error) { setStatus("Không tải được dữ liệu bước 2", error.message, true); toast(error.message); }
    finally { setBusy(button, false); }
  });
  $("minCr").addEventListener("input", updateCreditRange);
  $("maxCr").addEventListener("input", updateCreditRange);
  $("shiftSeg").addEventListener("click", event => {
    const button = event.target.closest("button[data-sh]");
    if (!button) return;
    document.querySelectorAll("#shiftSeg button").forEach(item => item.classList.toggle("active", item === button));
  });
  $("backStep1").addEventListener("click", () => setStep(1));
  $("backStep2").addEventListener("click", () => setStep(2));
  $("toStep3").addEventListener("click", event => createSchedule(event.currentTarget));
  document.querySelectorAll("#schStepper .st-item").forEach(item => item.addEventListener("click", () => {
    const target = Number(item.dataset.step);
    if (target === 2 && currentStep === 1) {
      $("toStep2").click();
      return;
    }
    if (target < 3) setStep(target);
  }));
  $("optList").addEventListener("click", event => {
    const saveButton = event.target.closest("button[data-save-option]");
    if (saveButton) {
      event.stopPropagation();
      const option = options.find(item => String(item.optionId) === String(saveButton.dataset.saveOption));
      if (option && !saveButton.disabled) openSaveModal(option);
      return;
    }
    const card = event.target.closest(".opt-card");
    if (!card) return;
    activeOptionId = Number(card.dataset.oid);
    weeklySchedule = null;
    renderOptions();
    loadWeekly(activeOptionId);
  });
  $("ttBody").addEventListener("click", event => {
    const button = event.target.closest("button[data-edit-section]");
    if (button) openEditSection(Number(button.dataset.editSection), Number(button.dataset.course)).catch(error => toast(error.message));
  });
  $("btnDetailEval").addEventListener("click", openEvaluation);
  $("btnExportPdf").addEventListener("click", () => downloadExport("PDF").catch(error => toast(error.message)));
  $("btnExportPng").addEventListener("click", () => downloadExport("PNG").catch(error => toast(error.message)));
  $("btnSavePlan").addEventListener("click", () => openSaveModal());
  $("confirmSaveTt").addEventListener("click", saveSchedule);
  $("closeSaveTt").addEventListener("click", () => closeOverlay("saveTtOverlay"));
  $("cancelSaveTt").addEventListener("click", () => closeOverlay("saveTtOverlay"));
  $("btnSavedSchedules").addEventListener("click", showSavedSchedules);
  $("refreshSavedSchedules").addEventListener("click", refreshSavedSchedules);
  $("backToSavedSchedules").addEventListener("click", () => {
    $("savedScheduleDetail").hidden = true;
    $("savedSchedulesList").hidden = false;
    activeSavedScheduleId = null;
  });
  $("savedSchedulesList").addEventListener("click", handleSavedAction);
  $("openCompare").addEventListener("click", openCompare);
  $("closeCompare").addEventListener("click", () => closeOverlay("compareOverlay"));
  $("cmpGrid").addEventListener("change", event => {
    const checkbox = event.target.closest("input[data-compare]");
    if (!checkbox) return;
    const id = Number(checkbox.dataset.compare);
    if (checkbox.checked) {
      if (selectedForCompare.size >= 3) { checkbox.checked = false; return toast("Có thể so sánh tối đa 3 phương án."); }
      selectedForCompare.add(id);
    } else selectedForCompare.delete(id);
  });
  $("cmpGrid").addEventListener("click", event => {
    if (event.target.closest("#runCompare")) return compareSelected();
    const pick = event.target.closest("button[data-pick]");
    if (!pick) return;
    activeOptionId = Number(pick.dataset.pick);
    closeOverlay("compareOverlay");
    renderOptions();
    loadWeekly(activeOptionId);
  });
  $("prevWeek").addEventListener("click", () => { if (weekIndex > 0) { weekIndex--; updateWeekLabel(); } });
  $("nextWeek").addEventListener("click", () => {
    if (!scheduleRange || !scheduleRange.startDate || !scheduleRange.endDate) { weekIndex++; updateWeekLabel(); return; }
    const start = new Date(`${scheduleRange.startDate}T00:00:00`);
    const nextEnd = new Date(start);
    nextEnd.setDate(nextEnd.getDate() + (weekIndex + 1) * 7 + 6);
    if (nextEnd <= new Date(`${scheduleRange.endDate}T00:00:00`)) { weekIndex++; updateWeekLabel(); }
  });
  $("btnUploadTranscript").addEventListener("click", () => $("transcriptInput").click());
  $("transcriptInput").addEventListener("change", event => {
    const file = event.target.files && event.target.files[0];
    if (file) uploadTranscript(file);
    event.target.value = "";
  });
  $("closeEditSection").addEventListener("click", () => closeOverlay("editSectionOverlay"));
  $("cancelEditSection").addEventListener("click", () => closeOverlay("editSectionOverlay"));
  $("confirmEditSection").addEventListener("click", applySectionEdit);
  $("closeEval").addEventListener("click", () => closeOverlay("evalOverlay"));
  ["saveTtOverlay", "compareOverlay", "editSectionOverlay", "evalOverlay", "manualCourseOverlay"].forEach(id => {
    $(id).addEventListener("mousedown", event => { if (event.target === $(id)) closeOverlay(id); });
  });
  window.addEventListener("smartedu:show-saved-schedules", refreshSavedSchedules);
  initializeSchedule();
}, { once: true });
