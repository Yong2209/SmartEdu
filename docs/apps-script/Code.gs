function doPost(e) {
  const reply = ok => ContentService.createTextOutput(ok ? "SMARTEDU_OK" : "REJECTED");
  try {
    if (!e || !e.postData || e.postData.contents.length > 2048) return reply(false);
    const p = JSON.parse(e.postData.contents);
    const key = PropertiesService.getScriptProperties().getProperty("OTP_SECRET");
    if (!key || key.length < 32 || p.secret !== key) return reply(false);
    if (typeof p.to !== "string" || p.to.length > 254 || !/^[^\s,;<>@]+@[^\s,;<>@]+\.[^\s,;<>@]+$/.test(p.to)
        || typeof p.code !== "string" || !/^[0-9]{6}$/.test(p.code)
        || !["verify", "reset"].includes(p.action)
        || !Number.isInteger(p.minutes) || p.minutes < 1 || p.minutes > 1440) return reply(false);
    const title = p.action === "reset" ? "Khôi phục mật khẩu" : "Xác thực email";
    MailApp.sendEmail({
      to: p.to, name: "SmartEdu", subject: "SmartEdu | " + title,
      body: title + "\nMã OTP của bạn là " + p.code + ". Mã có hiệu lực trong " + p.minutes + " phút. Không chia sẻ mã này với bất kỳ ai. Nếu bạn không yêu cầu, hãy bỏ qua email này."
    });
    return reply(true);
  } catch (err) {
    return reply(false);
  }
}
