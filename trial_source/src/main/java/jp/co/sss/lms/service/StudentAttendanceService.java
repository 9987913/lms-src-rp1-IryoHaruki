package jp.co.sss.lms.service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.validation.BindingResult;

import jp.co.sss.lms.dto.AttendanceManagementDto;
import jp.co.sss.lms.dto.LoginUserDto;
import jp.co.sss.lms.entity.TStudentAttendance;
import jp.co.sss.lms.enums.AttendanceStatusEnum;
import jp.co.sss.lms.form.AttendanceForm;
import jp.co.sss.lms.form.DailyAttendanceForm;
import jp.co.sss.lms.mapper.TStudentAttendanceMapper;
import jp.co.sss.lms.util.AttendanceUtil;
import jp.co.sss.lms.util.Constants;
import jp.co.sss.lms.util.DateUtil;
import jp.co.sss.lms.util.LoginUserUtil;
import jp.co.sss.lms.util.MessageUtil;
import jp.co.sss.lms.util.TrainingTime;

/**
 * 勤怠情報（受講生入力）サービス
 * 
 * @author 東京ITスクール
 */
@Service
public class StudentAttendanceService {

	@Autowired
	private DateUtil dateUtil;
	@Autowired
	private AttendanceUtil attendanceUtil;
	@Autowired
	private MessageUtil messageUtil;
	@Autowired
	private LoginUserUtil loginUserUtil;
	@Autowired
	private LoginUserDto loginUserDto;
	@Autowired
	private TStudentAttendanceMapper tStudentAttendanceMapper;

	/**
	 * 勤怠一覧情報取得
	 * 
	 * @param courseId
	 * @param lmsUserId
	 * @return 勤怠管理画面用DTOリスト
	 */
	public List<AttendanceManagementDto> getAttendanceManagement(Integer courseId,
			Integer lmsUserId) {

		// 勤怠管理リストの取得
		List<AttendanceManagementDto> attendanceManagementDtoList = tStudentAttendanceMapper
				.getAttendanceManagement(courseId, lmsUserId, Constants.DB_FLG_FALSE);
		for (AttendanceManagementDto dto : attendanceManagementDtoList) {
			// 中抜け時間を設定
			if (dto.getBlankTime() != null) {
				TrainingTime blankTime = attendanceUtil.calcBlankTime(dto.getBlankTime());
				dto.setBlankTimeValue(String.valueOf(blankTime));
			}
			// 遅刻早退区分判定
			AttendanceStatusEnum statusEnum = AttendanceStatusEnum.getEnum(dto.getStatus());
			if (statusEnum != null) {
				dto.setStatusDispName(statusEnum.name);
			}
		}

		return attendanceManagementDtoList;
	}

	/**
	 * 出退勤更新前のチェック
	 * 
	 * @param attendanceType
	 * @return エラーメッセージ
	 */
	public String punchCheck(Short attendanceType) {
		Date trainingDate = attendanceUtil.getTrainingDate();
		// 権限チェック
		if (!loginUserUtil.isStudent()) {
			return messageUtil.getMessage(Constants.VALID_KEY_AUTHORIZATION);
		}
		// 研修日チェック
		if (!attendanceUtil.isWorkDay(loginUserDto.getCourseId(), trainingDate)) {
			return messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_NOTWORKDAY);
		}
		// 登録情報チェック
		TStudentAttendance tStudentAttendance = tStudentAttendanceMapper
				.findByLmsUserIdAndTrainingDate(loginUserDto.getLmsUserId(), trainingDate,
						Constants.DB_FLG_FALSE);
		switch (attendanceType) {
		case Constants.CODE_VAL_ATWORK:
			if (tStudentAttendance != null
					&& !tStudentAttendance.getTrainingStartTime().equals("")) {
				// 本日の勤怠情報は既に入力されています。直接編集してください。
				return messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_PUNCHALREADYEXISTS);
			}
			break;
		case Constants.CODE_VAL_LEAVING:
			if (tStudentAttendance == null
					|| tStudentAttendance.getTrainingStartTime().equals("")) {
				// 出勤情報がないため退勤情報を入力出来ません。
				return messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_PUNCHINEMPTY);
			}
			if (!tStudentAttendance.getTrainingEndTime().equals("")) {
				// 本日の勤怠情報は既に入力されています。直接編集してください。
				return messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_PUNCHALREADYEXISTS);
			}
			TrainingTime trainingStartTime = new TrainingTime(
					tStudentAttendance.getTrainingStartTime());
			TrainingTime trainingEndTime = new TrainingTime();
			if (trainingStartTime.compareTo(trainingEndTime) > 0) {
				// 退勤時刻は出勤時刻より後でなければいけません。
				return messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_TRAININGTIMERANGE);
			}
			break;
		}
		return null;
	}

	/**
	 * 出勤ボタン処理
	 * 
	 * @return 完了メッセージ
	 */
	public String setPunchIn() {
		// 当日日付
		Date date = new Date();
		// 本日の研修日
		Date trainingDate = attendanceUtil.getTrainingDate();
		// 現在の研修時刻
		TrainingTime trainingStartTime = new TrainingTime();
		// 遅刻早退ステータス
		AttendanceStatusEnum attendanceStatusEnum = attendanceUtil.getStatus(trainingStartTime,
				null);
		// 研修日の勤怠情報取得
		TStudentAttendance tStudentAttendance = tStudentAttendanceMapper
				.findByLmsUserIdAndTrainingDate(loginUserDto.getLmsUserId(), trainingDate,
						Constants.DB_FLG_FALSE);
		if (tStudentAttendance == null) {
			// 登録処理
			tStudentAttendance = new TStudentAttendance();
			tStudentAttendance.setLmsUserId(loginUserDto.getLmsUserId());
			tStudentAttendance.setTrainingDate(trainingDate);
			tStudentAttendance.setTrainingStartTime(trainingStartTime.toString());
			tStudentAttendance.setTrainingEndTime("");
			tStudentAttendance.setStatus(attendanceStatusEnum.code);
			tStudentAttendance.setNote("");
			tStudentAttendance.setAccountId(loginUserDto.getAccountId());
			tStudentAttendance.setDeleteFlg(Constants.DB_FLG_FALSE);
			tStudentAttendance.setFirstCreateUser(loginUserDto.getLmsUserId());
			tStudentAttendance.setFirstCreateDate(date);
			tStudentAttendance.setLastModifiedUser(loginUserDto.getLmsUserId());
			tStudentAttendance.setLastModifiedDate(date);
			tStudentAttendance.setBlankTime(null);
			tStudentAttendanceMapper.insert(tStudentAttendance);
		} else {
			// 更新処理
			tStudentAttendance.setTrainingStartTime(trainingStartTime.toString());
			tStudentAttendance.setStatus(attendanceStatusEnum.code);
			tStudentAttendance.setDeleteFlg(Constants.DB_FLG_FALSE);
			tStudentAttendance.setLastModifiedUser(loginUserDto.getLmsUserId());
			tStudentAttendance.setLastModifiedDate(date);
			tStudentAttendanceMapper.update(tStudentAttendance);
		}
		// 完了メッセージ
		return messageUtil.getMessage(Constants.PROP_KEY_ATTENDANCE_UPDATE_NOTICE);
	}

	/**
	 * 退勤ボタン処理
	 * 
	 * @return 完了メッセージ
	 */
	public String setPunchOut() {
		// 当日日付
		Date date = new Date();
		// 本日の研修日
		Date trainingDate = attendanceUtil.getTrainingDate();
		// 研修日の勤怠情報取得
		TStudentAttendance tStudentAttendance = tStudentAttendanceMapper
				.findByLmsUserIdAndTrainingDate(loginUserDto.getLmsUserId(), trainingDate,
						Constants.DB_FLG_FALSE);
		// 出退勤時刻
		TrainingTime trainingStartTime = new TrainingTime(
				tStudentAttendance.getTrainingStartTime());
		TrainingTime trainingEndTime = new TrainingTime();
		// 遅刻早退ステータス
		AttendanceStatusEnum attendanceStatusEnum = attendanceUtil.getStatus(trainingStartTime,
				trainingEndTime);
		// 更新処理
		tStudentAttendance.setTrainingEndTime(trainingEndTime.toString());
		tStudentAttendance.setStatus(attendanceStatusEnum.code);
		tStudentAttendance.setDeleteFlg(Constants.DB_FLG_FALSE);
		tStudentAttendance.setLastModifiedUser(loginUserDto.getLmsUserId());
		tStudentAttendance.setLastModifiedDate(date);
		tStudentAttendanceMapper.update(tStudentAttendance);
		// 完了メッセージ
		return messageUtil.getMessage(Constants.PROP_KEY_ATTENDANCE_UPDATE_NOTICE);
	}

	/**
	 * 勤怠フォームへ設定
	 * @param attendanceManagementDtoList
	 * @return 勤怠編集フォーム
	 * 
	 * 
	 */
	public AttendanceForm setAttendanceForm(
			List<AttendanceManagementDto> attendanceManagementDtoList) {

		AttendanceForm attendanceForm = new AttendanceForm();
		attendanceForm.setAttendanceList(new ArrayList<DailyAttendanceForm>());
		attendanceForm.setLmsUserId(loginUserDto.getLmsUserId());
		attendanceForm.setUserName(loginUserDto.getUserName());
		attendanceForm.setLeaveFlg(loginUserDto.getLeaveFlg());
		attendanceForm.setBlankTimes(attendanceUtil.setBlankTime());
		attendanceForm.setHourMap(attendanceUtil.getHourMap());
		attendanceForm.setMinuteMap(attendanceUtil.getMinuteMap());

		// 途中退校している場合のみ設定
		if (loginUserDto.getLeaveDate() != null) {
			attendanceForm
					.setLeaveDate(dateUtil.dateToString(loginUserDto.getLeaveDate(), "yyyy-MM-dd"));
			attendanceForm.setDispLeaveDate(
					dateUtil.dateToString(loginUserDto.getLeaveDate(), "yyyy年M月d日"));
		}

		// 勤怠管理リストの件数分、日次の勤怠フォームに移し替え
		for (AttendanceManagementDto attendanceManagementDto : attendanceManagementDtoList) {
			DailyAttendanceForm dailyAttendanceForm = new DailyAttendanceForm();
			dailyAttendanceForm
					.setStudentAttendanceId(attendanceManagementDto.getStudentAttendanceId());
			dailyAttendanceForm
					.setTrainingDate(dateUtil.toString(attendanceManagementDto.getTrainingDate()));
			dailyAttendanceForm
					.setTrainingStartTime(attendanceManagementDto.getTrainingStartTime());
			dailyAttendanceForm
					.setTrainingEndTime(attendanceManagementDto.getTrainingEndTime());

			/* 井料遥貴-Task26
			出勤時間の変換処理：勤怠Utilを呼び出し、時刻を時と分のInteger型に詰めなおしている。*/
			dailyAttendanceForm
					.setTrainingStartHourTime(attendanceUtil.getHour(attendanceManagementDto.getTrainingStartTime()));
			dailyAttendanceForm
					.setTrainingStartMinuteTime(
							attendanceUtil.getMinute(attendanceManagementDto.getTrainingStartTime()));
			//退勤時間の変換処理：勤怠Utilを呼び出し、時刻を時と分のInteger型に詰めなおしている。
			dailyAttendanceForm
					.setTrainingEndHourTime(attendanceUtil.getHour(attendanceManagementDto.getTrainingEndTime()));
			dailyAttendanceForm
					.setTrainingEndMinuteTime(attendanceUtil.getMinute(attendanceManagementDto.getTrainingEndTime()));

			if (attendanceManagementDto.getBlankTime() != null) {
				dailyAttendanceForm.setBlankTime(attendanceManagementDto.getBlankTime());
				dailyAttendanceForm.setBlankTimeValue(String.valueOf(
						attendanceUtil.calcBlankTime(attendanceManagementDto.getBlankTime())));
			}
			dailyAttendanceForm.setStatus(String.valueOf(attendanceManagementDto.getStatus()));
			dailyAttendanceForm.setNote(attendanceManagementDto.getNote());
			dailyAttendanceForm.setSectionName(attendanceManagementDto.getSectionName());
			dailyAttendanceForm.setIsToday(attendanceManagementDto.getIsToday());
			dailyAttendanceForm.setDispTrainingDate(dateUtil
					.dateToString(attendanceManagementDto.getTrainingDate(), "yyyy年M月d日(E)"));
			dailyAttendanceForm.setStatusDispName(attendanceManagementDto.getStatusDispName());

			attendanceForm.getAttendanceList().add(dailyAttendanceForm);
		}

		return attendanceForm;

	}

	/**
	 * 入力された出勤・退勤時間をhh:mm形式に設定
	 * @author 井料遥貴 - Task.26
	 * @param attendanceForm
	 * @return なし
	 */
	public void formatConversion(AttendanceForm attendanceForm) {
		for (DailyAttendanceForm dailyAttendanceForm : attendanceForm.getAttendanceList()) {

			//出勤時間の空欄チェック
			if (dailyAttendanceForm.getTrainingStartHourTime() != null
					&& dailyAttendanceForm.getTrainingStartMinuteTime() != null) {
				//時をInteger型に修正（出勤時間）
				Integer startHourTime = dailyAttendanceForm.getTrainingStartHourTime();
				//一覧表示の出勤時間に合うよう時をString型に修正
				String startHourTimeStr = String.format("%02d", startHourTime);

				//分をInteger型に修正（出勤時間）
				Integer startMinuteTime = dailyAttendanceForm.getTrainingStartMinuteTime();
				//一覧表示の出勤時間に合うよう時をString型に修正
				String startMinuteTimeStr = String.format("%02d", startMinuteTime);

				//4文字の文字列に結合(hh:mm)
				String startTime = startHourTimeStr + startMinuteTimeStr;
				//4文字の文字列を画面の出勤時間にセットする。
				dailyAttendanceForm.setTrainingStartTime(startTime);

			} else {
				//出勤時間がnullの場合はnullをセットする。
				dailyAttendanceForm.setTrainingStartTime(null);
			}

			//退勤時間の空欄チェック
			if (dailyAttendanceForm.getTrainingEndHourTime() != null
					&& dailyAttendanceForm.getTrainingEndMinuteTime() != null) {

				//時をInteger型に修正（退勤時間）
				Integer endHourTime = dailyAttendanceForm.getTrainingEndHourTime();
				//一覧表示の出勤時間に合うよう時をString型に修正
				String endHourTimeStr = String.format("%02d", endHourTime);

				//分をInteger型に修正（退勤時間）
				Integer endMinuteTime = dailyAttendanceForm.getTrainingEndMinuteTime();
				//一覧表示の出勤時間に合うよう時をString型に修正
				String endMinuteTimeStr = String.format("%02d", endMinuteTime);

				//4文字の文字列に結合(hh:mm)
				String endTime = endHourTimeStr + endMinuteTimeStr;
				//4文字の文字列を画面の出勤時間にセットする。
				dailyAttendanceForm.setTrainingEndTime(endTime);

			} else {
				//退勤時間がnullの場合はnullをセットする。
				dailyAttendanceForm.setTrainingEndTime(null);
			}
		}
	}

	/**
	 * 勤怠入力の際のチェック
	 * @author 井料遥貴 - Task.27
	 * @param attendanceForm・result(BindingResult)
	 * @return なし
	 */
	public void updateInputCheck(AttendanceForm attendanceForm, BindingResult result) {
		for (DailyAttendanceForm dailyAttendanceForm : attendanceForm.getAttendanceList()) {
			//備考欄の文字数上限チェック - Task.27
			if (dailyAttendanceForm.getNote().length() > 100) {
				result.rejectValue(
						"attendanceList[12].note",
						"maxlength",
						new Object[] { "備考", 100 },
						"備考の長さが100を超えています。");
			} else {

			}
			//出勤時間(時)の未入力チェック - Task.27
			if (dailyAttendanceForm.getTrainingStartHourTime() == null &&
					dailyAttendanceForm.getTrainingStartMinuteTime() != null) {

				result.rejectValue(
						"attendanceList[4].trainingStartHourTime",
						"input.invalid",
						new Object[] { "出勤時間(時)" },
						"出勤時間(時)が正しく入力されていません。");
			} else {

			}
			//出勤時間(分)の未入力チェック - Task.27
			if (dailyAttendanceForm.getTrainingStartHourTime() != null &&
					dailyAttendanceForm.getTrainingStartMinuteTime() == null) {

				result.rejectValue(
						"attendanceList[5].trainingStartMinuteTime",
						"input.invalid",
						new Object[] { "出勤時間(分)" },
						"出勤時間(分)が正しく入力されていません。");
			} else {

			}
			//退勤時間(時)の未入力チェック - Task.27
			if (dailyAttendanceForm.getTrainingEndHourTime() == null &&
					dailyAttendanceForm.getTrainingEndMinuteTime() != null) {

				result.rejectValue(
						"attendanceList[7].trainingEndHourTime",
						"input.invalid",
						new Object[] { "退勤時間(時)" },
						"退勤時間(時)が正しく入力されていません。");
			} else {

			}
			//退勤時間(分)の未入力チェック - Task.27
			if (dailyAttendanceForm.getTrainingEndHourTime() != null &&
					dailyAttendanceForm.getTrainingEndMinuteTime() == null) {

				result.rejectValue(
						"attendanceList[8].trainingEndMinuteTime",
						"input.invalid",
						new Object[] { "退勤時間(分)" },
						"退勤時間(分)が正しく入力されていません。");
			} else {

			}
			//退勤時間入力時の出勤時間未入力チェック - Task.27
			if (dailyAttendanceForm.getTrainingStartHourTime() == null &&
					dailyAttendanceForm.getTrainingStartMinuteTime() == null &&
					dailyAttendanceForm.getTrainingEndTime() != null) {
				result.rejectValue(
						"attendanceList[3].trainingStartTime",
						"attendance.punchInEmpty",
						"出勤情報がないため退勤情報を入力出来ません。");
			} else {

			}
			//中抜け時間入力時の出勤時間未入力チェック - Task.27
			if (dailyAttendanceForm.getBlankTime() != null) {
				if (dailyAttendanceForm.getTrainingStartTime() == null &&
						dailyAttendanceForm.getTrainingEndTime() == null) {

					result.rejectValue(
							"attendanceList[3].trainingStartTime",
							"input.invalid",
							new Object[] { "出勤時間" },
							"出勤時間が正しく入力されていません。");
				} else {
				}
			} else {

			}
			//チェックのために必要な変数設定(分で比較を行うため) - Task.27
			if (dailyAttendanceForm.getTrainingStartTime() != null &&
					dailyAttendanceForm.getTrainingEndTime() != null) {

				Integer startHourTime = dailyAttendanceForm.getTrainingStartHourTime();
				Integer startMinuteTime = dailyAttendanceForm.getTrainingStartMinuteTime();
				Integer incrementedStartTime = startMinuteTime + startHourTime * 60;

				Integer endHourTime = dailyAttendanceForm.getTrainingEndHourTime();
				Integer endMinuteTime = dailyAttendanceForm.getTrainingEndMinuteTime();
				Integer incrementedEndTime = endMinuteTime + endHourTime * 60;

				Integer incrementedWorkTime = incrementedEndTime - incrementedStartTime;
				//出勤時間と退勤時間の前後関係チェック - Task.27
				if (dailyAttendanceForm.getTrainingStartTime() != null &&
						dailyAttendanceForm.getTrainingEndTime() != null) {
					if (incrementedEndTime <= incrementedStartTime) {
						Integer sentenceNumber = dailyAttendanceForm.getStudentAttendanceId();
						
						result.rejectValue(
								"attendanceList[3].trainingStartTime",
								"attendance.trainingTimeRange",
								new Object[] {sentenceNumber + "行目"},
								"退勤時刻は出勤時刻より後でなければいけません。");
					} else {
					}
				} else {

				}
				//勤務時間と中抜け時間の関係性チェック - Task.27
				if (dailyAttendanceForm.getBlankTime() != null) {
					if (dailyAttendanceForm.getBlankTime() >= incrementedWorkTime) {
						result.rejectValue(
								"attendanceList[9].blankTime",
								"attendance.blankTimeError",
								"中抜け時間が勤務時間を超えています。");
					} else {
					}
				} else {
				}
			} else {

			}
		}
	}

	/**
	 * 勤怠登録・更新処理
	 * 
	 * @param attendanceForm
	 * @return 完了メッセージ
	 * @throws ParseException
	 */
	public String update(AttendanceForm attendanceForm) throws ParseException {

		Integer lmsUserId = loginUserUtil.isStudent() ? loginUserDto.getLmsUserId()
				: attendanceForm.getLmsUserId();

		// 現在の勤怠情報（受講生入力）リストを取得
		List<TStudentAttendance> tStudentAttendanceList = tStudentAttendanceMapper
				.findByLmsUserId(lmsUserId, Constants.DB_FLG_FALSE);

		// 入力された情報を更新用のエンティティに移し替え
		Date date = new Date();
		for (DailyAttendanceForm dailyAttendanceForm : attendanceForm.getAttendanceList()) {

			// 更新用エンティティ作成
			TStudentAttendance tStudentAttendance = new TStudentAttendance();
			// 日次勤怠フォームから更新用のエンティティにコピー
			BeanUtils.copyProperties(dailyAttendanceForm, tStudentAttendance);
			// 研修日付
			tStudentAttendance
					.setTrainingDate(dateUtil.parse(dailyAttendanceForm.getTrainingDate()));
			// 現在の勤怠情報リストのうち、研修日が同じものを更新用エンティティで上書き
			for (TStudentAttendance entity : tStudentAttendanceList) {
				if (entity.getTrainingDate().equals(tStudentAttendance.getTrainingDate())) {
					tStudentAttendance = entity;
					break;
				}
			}
			tStudentAttendance.setLmsUserId(lmsUserId);
			tStudentAttendance.setAccountId(loginUserDto.getAccountId());
			// 出勤時刻整形
			TrainingTime trainingStartTime = null;
			trainingStartTime = new TrainingTime(dailyAttendanceForm.getTrainingStartTime());
			tStudentAttendance.setTrainingStartTime(trainingStartTime.getFormattedString());
			// 退勤時刻整形
			TrainingTime trainingEndTime = null;
			trainingEndTime = new TrainingTime(dailyAttendanceForm.getTrainingEndTime());
			tStudentAttendance.setTrainingEndTime(trainingEndTime.getFormattedString());
			// 中抜け時間
			tStudentAttendance.setBlankTime(dailyAttendanceForm.getBlankTime());
			// 遅刻早退ステータス
			if ((trainingStartTime != null || trainingEndTime != null)
					&& !dailyAttendanceForm.getStatusDispName().equals("欠席")) {
				AttendanceStatusEnum attendanceStatusEnum = attendanceUtil
						.getStatus(trainingStartTime, trainingEndTime);
				tStudentAttendance.setStatus(attendanceStatusEnum.code);
			}
			// 備考
			tStudentAttendance.setNote(dailyAttendanceForm.getNote());
			// 更新者と更新日時
			tStudentAttendance.setLastModifiedUser(loginUserDto.getLmsUserId());
			tStudentAttendance.setLastModifiedDate(date);
			// 削除フラグ
			tStudentAttendance.setDeleteFlg(Constants.DB_FLG_FALSE);
			// 登録用Listへ追加
			tStudentAttendanceList.add(tStudentAttendance);
		}
		// 登録・更新処理
		for (TStudentAttendance tStudentAttendance : tStudentAttendanceList) {
			if (tStudentAttendance.getStudentAttendanceId() == null) {
				tStudentAttendance.setFirstCreateUser(loginUserDto.getLmsUserId());
				tStudentAttendance.setFirstCreateDate(date);
				tStudentAttendanceMapper.insert(tStudentAttendance);
			} else {
				tStudentAttendanceMapper.update(tStudentAttendance);
			}
		}
		// 完了メッセージ
		return messageUtil.getMessage(Constants.PROP_KEY_ATTENDANCE_UPDATE_NOTICE);
	}

	/**
	 * 過去日の未入力チェック
	 * 
	 * @author 井料遥貴 - Task.25
	 * @return チェック結果（true/false）
	 * @throws ParseException
	 */
	public Boolean notEnterCheck() throws ParseException {

		Date today = new Date();
		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
		String todayStr = sdf.format(today);
		today = sdf.parse(todayStr);

		Integer unenteredCount = tStudentAttendanceMapper.notEnterCount(loginUserDto.getLmsUserId(),
				Constants.DB_FLG_FALSE, today);

		return unenteredCount > 0;
	}
}
