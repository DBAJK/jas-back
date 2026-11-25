package jas.jasback.domain.erd.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ErdDao {
    BaseMap selectErdByProject(BaseMap body);

    List<BaseMap> selectErdSubjectList(BaseMap body);

    List<BaseMap> selectErdTableList(BaseMap body);

    List<BaseMap> selectErdColumnList(BaseMap body);

    List<BaseMap> selectErdRelationList(BaseMap body);

    List<BaseMap> selectErdRelationColumnList(BaseMap body);

    int insertErd(BaseMap body);

    int updateErd(BaseMap body);

    int deleteErdTables(BaseMap body);

    int deleteErdSubjects(BaseMap body);

    int insertErdSubjects(BaseMap body);

    int insertErdTables(BaseMap body);

    int insertErdColumns(BaseMap body);

    int insertErdRelations(BaseMap body);

    int insertErdRelationColumns(BaseMap body);

    // 저장 이력 = 커밋
    BaseMap lockErd(BaseMap body);

    BaseMap selectNextErdCommitNo(BaseMap body);

    int insertErdHistory(BaseMap body);

    List<BaseMap> selectErdHistoryList(BaseMap body);

    BaseMap selectErdHistory(BaseMap body);

    BaseMap selectErdCommit(BaseMap body);

    BaseMap selectLastErdHistory(BaseMap body);

    int linkLegacyHistory(BaseMap body);

    // 브랜치
    List<BaseMap> selectErdBranchList(BaseMap body);

    BaseMap selectErdBranch(BaseMap body);

    BaseMap selectErdMainBranch(BaseMap body);

    BaseMap selectErdBranchByName(BaseMap body);

    int insertErdBranch(BaseMap body);

    int updateErdBranchHead(BaseMap body);

    int deleteErdBranch(BaseMap body);

    // 프로젝트 표준 : 최신 차수의 사용 중인 표준용어 (+ 연결된 최신 도메인). ERD 컬럼이 표준인지 보는 기준
    List<BaseMap> selectStdTermList(BaseMap body);
}
