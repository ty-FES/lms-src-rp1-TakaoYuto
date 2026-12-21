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
import org.springframework.validation.FieldError;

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
 * @author 高尾宙翔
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
	 * 
	 * @param attendanceManagementDtoList
	 * @return 勤怠編集フォーム
	 */
	public AttendanceForm setAttendanceForm(
			List<AttendanceManagementDto> attendanceManagementDtoList) {

		AttendanceForm attendanceForm = new AttendanceForm();
		attendanceForm.setAttendanceList(new ArrayList<DailyAttendanceForm>());
		attendanceForm.setLmsUserId(loginUserDto.getLmsUserId());
		attendanceForm.setUserName(loginUserDto.getUserName());
		attendanceForm.setLeaveFlg(loginUserDto.getLeaveFlg());
		
		//高尾宙翔-Task26:時間マップを取得
		attendanceForm.setHourTimes(attendanceUtil.getHourMap());
		//高尾宙翔-Task26:分マップを取得
		attendanceForm.setMinuteTimes(attendanceUtil.getMinuteMap());
		
		attendanceForm.setBlankTimes(attendanceUtil.setBlankTime());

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
			
			//高尾宙翔-Task26:出勤時間の移し替え
			String startTimeString=attendanceManagementDto.getTrainingStartTime();
			dailyAttendanceForm
					.setTrainingStartTime(startTimeString);
			dailyAttendanceForm
					.setTrainingStartTimeHour(attendanceUtil.getHour(startTimeString));
			dailyAttendanceForm
					.setTrainingStartTimeMinute(attendanceUtil.getMinute(startTimeString));
			
			//高尾宙翔-Task26:退勤時間の移し替え
			String endTimeString=attendanceManagementDto.getTrainingEndTime();
			dailyAttendanceForm
					.setTrainingEndTime(endTimeString);
			dailyAttendanceForm
					.setTrainingEndTimeHour(attendanceUtil.getHour(endTimeString));
			dailyAttendanceForm
					.setTrainingEndTimeMinute(attendanceUtil.getMinute(endTimeString));
			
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
	 * @author 高尾宙翔-Task25
	 * @return 未入力日が0より大きい場合]:true,そうでない場合はfalseを戻す。
	 * @throws ParseException
	 */
	public Boolean notEnterCheck() throws ParseException{
		
		//本日の日付を取得
		Date today=new Date();
		
		//書式化文字列の宣言
		SimpleDateFormat sdf=new SimpleDateFormat("yyyy年M月d日(E)");
		
		//Date型の日付をString型へ変換
		String str=sdf.format(today);
		
		//String型へ変換したDate型へ変換
		today=sdf.parse(str);
		
		//引数情報の挿入
		Integer lmsUserId=loginUserDto.getLmsUserId();
		Short deleteFlg=Constants.DB_FLG_FALSE;
		
		//未入力件数の取得
		Integer count = tStudentAttendanceMapper.notEnterCount(lmsUserId, today,
				deleteFlg);
		//件数が0より大きければtrue、そうでなければfalse
		return count>0;
	}
	
	/**
	 * //出退勤の時間と分を変換しFormへセット
	 * @author 高尾宙翔-Task26
	 * @param attendanceForm
	 */
	public void formatConversion(AttendanceForm attendanceForm) {
		for(DailyAttendanceForm list:attendanceForm.getAttendanceList()) {
			
			//出勤時間の時の情報を取得
			Integer startHour=list.getTrainingStartTimeHour();
			//出勤時間の分の情報を取得
			Integer startMinute=list.getTrainingStartTimeMinute();
			
			//出勤時間の時・分ともに入力されていれば出勤時間に%02d:%02dの情報をセットする
			if(startHour!=null&&startMinute!=null) {
				String startTime = String.format("%02d:%02d", startHour, startMinute);
				list.setTrainingStartTime(startTime);
			}
			
			//退勤時間の時の情報を取得
			Integer endHour=list.getTrainingEndTimeHour();
			//退勤時間の分の情報を取得
			Integer endMinute=list.getTrainingEndTimeMinute();
			
			//退勤時間の時・分ともに入力されていれば出勤時間に%02d:%02dの情報をセットする
			if(endHour!=null&&endMinute!=null) {
				String endTime = String.format("%02d:%02d", endHour, endMinute);
				list.setTrainingEndTime(endTime);
			}
		}
	}
	/**
	 * @author 高尾宙翔-Task27
	 * @param attendanceForm
	 * @param result
	 */
	public void updateInputCheck(AttendanceForm attendanceForm,BindingResult result) {
		List<DailyAttendanceForm> list = attendanceForm.getAttendanceList();
		//listの件数分判定
		for (int i = 0; i < list.size(); i++) {
		    DailyAttendanceForm dailyForm = list.get(i);
		    String error;
		    
		    // 出勤時刻の入力判定条件式
		    boolean hasStartTime = (dailyForm.getTrainingStartTimeHour() != null && dailyForm.getTrainingStartTimeMinute() != null);
		    boolean isStartEmpty = (dailyForm.getTrainingStartTimeHour() == null && dailyForm.getTrainingStartTimeMinute() == null);
		    
		    //退勤時刻の入力判定条件式
		    boolean hasEndTime   = (dailyForm.getTrainingEndTimeHour() != null && dailyForm.getTrainingEndTimeMinute() != null);
		    boolean isEndEmpty   = (dailyForm.getTrainingEndTimeHour() == null && dailyForm.getTrainingEndTimeMinute() == null);
		    
		    //出退勤どちらも入力あり
		    boolean hasTriningTime=(hasStartTime&&hasEndTime);
		    
		    //備考の入力があり、入力文字数が100文字を超えている場合、エラーメッセージを設定
			if(dailyForm.getNote()!=null&&dailyForm.getNote().length()>100) {
				error=messageUtil.getMessage(Constants.VALID_KEY_MAXLENGTH,new String[]{"備考","100"});
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].note",error));
			}
			
			//出勤時刻の時だけ、分だけのような片側未入力の場合、エラーメッセージを設定
			if (dailyForm.getTrainingStartTimeHour() == null && dailyForm.getTrainingStartTimeMinute() != null) {
		        error = messageUtil.getMessage(Constants.INPUT_INVALID, new String[]{"出勤時間"});
		        result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeHour", error));
		    } else if (dailyForm.getTrainingStartTimeHour() != null && dailyForm.getTrainingStartTimeMinute() == null) {
		        error = messageUtil.getMessage(Constants.INPUT_INVALID, new String[]{"出勤時間"});
		        result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeMinute", error));
		    }
			
			//退勤時刻の時だけ、分だけのような片側未入力の場合、エラーメッセージを設定
			  if (dailyForm.getTrainingEndTimeHour() == null && dailyForm.getTrainingEndTimeMinute() != null) {
			        error = messageUtil.getMessage(Constants.INPUT_INVALID, new String[]{"退勤時間"});
			        result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeHour", error));
			    } else if (dailyForm.getTrainingEndTimeHour() != null && dailyForm.getTrainingEndTimeMinute() == null) {
			        error = messageUtil.getMessage(Constants.INPUT_INVALID, new String[]{"退勤時間"});
			        result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeMinute", error));
			    }
			  
			//出勤時刻の入力なし、退勤時刻の入力がありの場合、エラーメッセージを設定
			if(isStartEmpty&&hasEndTime) {
				error=messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_PUNCHINEMPTY);
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeHour",error));
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeMinute",error));
			}
			

			//研修時間が入力されている場合
			if(hasTriningTime) {
				int startTime=dailyForm.getTrainingStartTimeHour()*60+dailyForm.getTrainingStartTimeMinute();
				int endTime=dailyForm.getTrainingEndTimeHour()*60+dailyForm.getTrainingEndTimeMinute();
				//出勤時刻が退勤時刻より大きい場合、エラーメッセージを設定
				if(startTime>endTime) {
					error=messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_TRAININGTIMERANGE,new String[]{String.valueOf(i)});
					result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeHour",error));
					result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeMinute",error));
					result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeHour",error));
					result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeMinute",error));
				}
			}
			
			//出退勤の時間が未入力かつ、中抜け時間の入力がある場合、エラーメッセージを設定
			if(dailyForm.getBlankTime()!=null&&(isStartEmpty&&isEndEmpty)) {
				error=messageUtil.getMessage(Constants.INPUT_INVALID,new String[]{"出勤時間・退勤時間"});
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].blankTime",error));
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeHour",error));
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingStartTimeMinute",error));
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeHour",error));
				result.addError(new FieldError(result.getObjectName(), "attendanceList[" + i + "].trainingEndTimeMinute",error));
			}
			
			//中抜け時間が入力され、研修時間が入力されている場合
			if(dailyForm.getBlankTime()!=null&&hasTriningTime) {
				int startTime=dailyForm.getTrainingStartTimeHour()*60+dailyForm.getTrainingStartTimeMinute();
				int endTime=dailyForm.getTrainingEndTimeHour()*60+dailyForm.getTrainingEndTimeMinute();
				//中抜け時間が出退勤の差分から計算される最大受講時間よりも長い場合、エラーメッセージを設定
				if(dailyForm.getBlankTime()>(endTime-startTime)) {
					error=messageUtil.getMessage(Constants.VALID_KEY_ATTENDANCE_BLANKTIMEERROR);
					result.addError(new FieldError("attendanceForm", "attendanceList[" + i + "].blankTime",error));
				}
			}
		}
	}
}
