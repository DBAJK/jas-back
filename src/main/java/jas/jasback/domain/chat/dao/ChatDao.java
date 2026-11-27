package jas.jasback.domain.chat.dao;

import jas.jasback.com.BaseMap;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ChatDao {
    int insertDmChannel(BaseMap body);

    int insertProjectChannels(BaseMap body);

    int closeProjectChannels(BaseMap body);

    int joinPublicChannels(BaseMap body);

    int joinChannel(BaseMap body);

    List<BaseMap> getChannelList(BaseMap body);

    BaseMap getChannel(BaseMap body);

    BaseMap getChannelBySe(BaseMap body);

    BaseMap getChannelMemberCount(BaseMap body);

    List<BaseMap> getMessageList(BaseMap body);

    BaseMap getMessage(BaseMap body);

    List<BaseMap> searchMessageList(BaseMap body);

    List<BaseMap> getPinMessageList(BaseMap body);

    int insertMessage(BaseMap body);

    int updateCardData(BaseMap body);

    int updatePin(BaseMap body);

    int deleteMessage(BaseMap body);

    int countSysAdmin(BaseMap body);

    List<String> getMentionUserIds(BaseMap body);

    int updateLastRead(BaseMap body);

    int getManagerCount(BaseMap body);

    List<BaseMap> getManagerList(BaseMap body);

    String getUserNm(BaseMap body);
}
